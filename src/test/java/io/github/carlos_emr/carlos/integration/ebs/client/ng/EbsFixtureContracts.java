/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.ObjectFactory;
import ca.ontario.health.edt.ResourceAccess;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.hcv.HcvRequest;
import ca.ontario.health.hcv.HcvResults;
import ca.ontario.health.hcv.Person;
import ca.ontario.health.hcv.Requests;
import ca.ontario.health.hcv.ResponseID;
import jakarta.xml.bind.JAXBContext;
import org.apache.wss4j.dom.WSConstants;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.IOException;
import java.math.BigInteger;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.integration.ebs.client.ng.EbsHttpsTestFixture.*;

/** Validate the logical XML before response protection and after signed request verification. */
final class EbsFixtureContracts {
    private static final String HEALTH_NUMBER = "1234567890";
    private static final String VERSION = "AB";
    private static final String XOP = "http://www.w3.org/2004/08/xop/include";
    private static final ObjectFactory EDT = new ObjectFactory();
    private static final OntarioTestContracts CONTRACTS = OntarioTestContracts.load();
    private static final Schemas EDT_SCHEMAS = new Schemas("edt.xsd", "edt/EDTService", 4, 3);
    private static final Schemas HCV_SCHEMAS = new Schemas("hcv.xsd", "hcv/HCValidationService", 3, 4);

    private record Schemas(Schema body, Schema ebs, Schema idp, Schema fault) {
        Schemas(String fixture, String prefix, int body, int ebs) {
            this(load(fixture, prefix, body), load("ebs.xsd", prefix, ebs),
                    load("idp.xsd", prefix, 6), load("fault.xsd", prefix, 2));
        }
        private static Schema load(String fixture, String prefix, int number) {
            try {
                var factory = SchemaFactory.newDefaultInstance();
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                return factory.newSchema(CONTRACTS.select(fixture, prefix + ".xsd" + number + ".xsd"));
            } catch (SAXException invalid) {
                throw new ExceptionInInitializerError(invalid);
            }
        }
    }

    private static Schemas schemas(String operation) {
        return "validate".equals(operation) ? HCV_SCHEMAS : EDT_SCHEMAS;
    }

    static Requests request() {
        var row = new HcvRequest();
        row.setHealthNumber(HEALTH_NUMBER);
        row.setVersionCode(VERSION);
        row.getFeeServiceCodes().add("A001");
        var value = new Requests();
        value.getHcvRequest().add(row);
        return value;
    }

    private static void validateHeader(Document doc, String namespace, String name, Schema schema)
            throws IOException, SAXException {
        var matches = doc.getElementsByTagNameNS(namespace, name);
        if (matches.getLength() != 1) throw new IOException("Expected one " + name + " SOAP header");
        var logical = (Element) matches.item(0).cloneNode(true);
        // WSS4J adds the signature reference ID after JAXB. It is outside the business XSD.
        logical.removeAttributeNS(WSConstants.WSU_NS, "Id");
        schema.newValidator().validate(new DOMSource(logical));
    }

    static void validateRequest(Element operation, Map<String, byte[]> parts) throws IOException, SAXException {
        var schemas = schemas(operation.getLocalName());
        var doc = operation.getOwnerDocument();
        validateHeader(doc, EBS, "EBS", schemas.ebs);
        validateHeader(doc, IDP, "IDP", schemas.idp);
        // XSD sees base64Binary. Restore the actual MIME bytes in a copy, keeping the signed tree intact.
        var logical = (Element) operation.cloneNode(true);
        var includes = logical.getElementsByTagNameNS(XOP, "Include");
        while (includes.getLength() > 0) {
            var include = (Element) includes.item(0);
            var ref = include.getAttribute("href");
            byte[] content = ref.startsWith("cid:") ? parts.remove(ref.substring(4)) : null;
            if (content == null) throw new IOException("Unresolved request attachment");
            include.getParentNode().replaceChild(doc.createTextNode(Base64.getEncoder().encodeToString(content)), include);
        }
        if (!parts.isEmpty()) throw new IOException("Unreferenced request attachment");
        schemas.body.newValidator().validate(new DOMSource(logical));
    }

    static void declaredFault(JAXBContext binding, Element fault, String operation) throws Exception {
        var detail = fault.getOwnerDocument().createElementNS(null, "detail");
        fault.appendChild(detail);
        var bean = new ca.ontario.health.ebs.EbsFault();
        bean.setCode("FIXTURE-001");
        bean.setMessage("Synthetic processing error");
        var writer = binding.createMarshaller();
        writer.setSchema(schemas(operation).fault);
        writer.marshal(new ca.ontario.health.ebs.ObjectFactory().createEBSFault(bean), detail);
    }

    static void respond(JAXBContext binding, Element body, String operation, List<byte[]> payloads) throws Exception {
        var writer = binding.createMarshaller();
        writer.marshal(switch (operation) {
            case "validate" -> {
                var person = new Person();
                person.setHealthNumber(HEALTH_NUMBER);
                person.setVersionCode(VERSION);
                person.setResponseAction("Accept");
                person.setResponseCode("50");
                person.setResponseID(ResponseID.SUCCESS);
                person.setResponseDescription("Synthetic validation");
                var results = new HcvResults();
                results.setAuditUID(AUDIT);
                results.getResults().add(person);
                var hcv = new ca.ontario.health.hcv.ObjectFactory();
                var reply = hcv.createValidateResponse();
                reply.setResults(results);
                yield hcv.createValidateResponse(reply);
            }
            case "upload" -> {
                var reply = EDT.createUploadResponse();
                reply.setReturn(receipt(ResourceStatus.UPLOADED));
                yield EDT.createUploadResponse(reply);
            }
            case "submit" -> {
                var reply = EDT.createSubmitResponse();
                reply.setReturn(receipt(ResourceStatus.SUBMITTED));
                yield EDT.createSubmitResponse(reply);
            }
            case "update" -> {
                var reply = EDT.createUpdateResponse();
                reply.setReturn(receipt(ResourceStatus.UPLOADED));
                yield EDT.createUpdateResponse(reply);
            }
            case "delete" -> {
                var reply = EDT.createDeleteResponse();
                reply.setReturn(receipt(ResourceStatus.DELETED));
                yield EDT.createDeleteResponse(reply);
            }
            case "info" -> {
                var reply = EDT.createInfoResponse();
                reply.setReturn(detail());
                yield EDT.createInfoResponse(reply);
            }
            case "list" -> {
                var reply = EDT.createListResponse();
                reply.setReturn(detail());
                yield EDT.createListResponse(reply);
            }
            case "getTypeList" -> {
                var data = new TypeListData();
                data.setAccess(ResourceAccess.BOTH);
                data.setDescriptionEn("Synthetic");
                data.setDescriptionFr("Synthétique");
                data.setGroupRequired(false);
                data.setResourceType("fixture");
                data.setResult(success());
                var types = EDT.createTypeListResult();
                types.setAuditID(AUDIT);
                types.getData().add(data);
                var reply = EDT.createGetTypeListResponse();
                reply.setReturn(types);
                yield EDT.createGetTypeListResponse(reply);
            }
            case "download" -> {
                var result = EDT.createDownloadResult();
                result.setAuditID(AUDIT);
                for (byte[] content : payloads) {
                    var data = new DownloadData();
                    data.setResourceID(BigInteger.valueOf(result.getData().size() + 1L));
                    data.setResourceType("fixture");
                    data.setDescription("synthetic");
                    data.setContent(content);
                    data.setResult(success());
                    result.getData().add(data);
                }
                var reply = EDT.createDownloadResponse();
                reply.setReturn(result);
                yield EDT.createDownloadResponse(reply);
            }
            default -> throw new IOException("Unexpected synthetic EBS operation");
        }, body);
        validateResponse(operation, (Element) body.getFirstChild());
    }

    static void validateResponse(String operation, Element response) throws Exception {
        schemas(operation).body.newValidator().validate(new DOMSource(response));
    }

    private static CommonResult success() {
        var result = new CommonResult();
        result.setCode("IEDTS0001");
        result.setMsg("Synthetic success");
        return result;
    }

    private static ResourceResult receipt(ResourceStatus status) {
        var item = new ResponseResult();
        item.setResourceID(BigInteger.ONE);
        item.setStatus(status);
        item.setResult(success());
        var result = new ResourceResult();
        result.setAuditID(AUDIT);
        result.getResponse().add(item);
        return result;
    }

    private static Detail detail() {
        var item = new DetailData();
        item.setCreateTimestamp(DatatypeFactory.newDefaultInstance().newXMLGregorianCalendar("2026-01-02T03:04:05Z"));
        item.setResourceID(BigInteger.ONE);
        item.setResourceType("fixture");
        item.setStatus(ResourceStatus.DOWNLOADABLE);
        item.setResult(success());
        var result = new Detail();
        result.setAuditID(AUDIT);
        result.setResultSize(BigInteger.ONE);
        result.getData().add(item);
        return result;
    }
}
