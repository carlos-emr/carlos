# CARLOS DOM serialization

[Issue #7429](https://github.com/carlos-emr/carlos/issues/7429) removes Saxon-HE for
licensing reasons. The JDK supplies JAXP transformations, including the default
selected by libraries. Use `XmlUtils.createSecureTransformerFactory()` for a
transformer with external access disabled. For the CARLOS wire format use
`DomXml.serialize(node, indent)` for a string and `DomXml.utf8(node, indent)` for
bytes. Both complete serialization before returning. A failed archive write
still removes its staging file.

The format covers XML documents and element subtrees. It preserves inherited
namespace declarations, attribute order, empty text nodes, comments and processing
instructions. CDATA writes as escaped text. Antenatal saves use three spaces per
level, align wrapped attributes, and respect mixed content and `xml:space`.
The serializer refuses DTDs, entity references, other node types outside this
contract and HTML roots. CARLOS uses secure parsers that reject DTDs, and none of
the callers requests HTML output. The unused two-argument `UtilXML.toXML` overload
that emitted a system doctype was removed.

## Legacy input

These compatibility rules do **not** validate input. Some results cannot be read
as XML 1.0. Any change to these rules needs a separate decision at the data-entry
boundary, including how to handle existing database values.

- TAB and LF in attributes and CR in either context use uppercase hexadecimal
  references. Other C0 controls except NUL, C1 controls including DEL and U+2028
  use lowercase hexadecimal references. U+FFFE and U+FFFF pass through.
- A NUL is absent from output. It also toggles literal output for the remainder
  of that text node or attribute until another NUL. That can leave even markup
  characters unescaped. Do not treat this format as a sanitizer.
- A lone low surrogate can survive in a Java string. A high surrogate followed
  by an ordinary character is retained in compact text but combined in an
  attribute. An incomplete high surrogate at the end fails. Encoding to UTF-8
  refuses any unpaired surrogate left in the result.

## Reproducing the comparison

The first commit pins the release helpers' output before changing production
code. The ordinary tests require the JDK provider. The standalone comparison
uses an isolated loader with the platform loader as parent. It requires only
the old jars from the Maven cache, never a dependency or a test class path
entry in CARLOS. From a checkout built with JDK 25, run

```sh
mvn dependency:get -Dartifact=net.sf.saxon:Saxon-HE:11.6
java -cp target/classes scripts/CompareDomXml.java "$HOME/.m2/repository"
```

Supply the actual local repository directory if Maven uses a different one.
The comparison uses seeds 7429 and 202608, 10,000 documents per seed, both
indentation settings and both character and UTF-8 results. It compares bytes
directly, strings by UTF-16 value and refusals by whether serialization failed.
The run on JDK 25.0.3 produced **80,000 comparisons and zero differences**.
The corpus mixes parsed namespace-aware and namespace-unaware input, constructed
DOMs, leaf and mixed content, controls, malformed surrogate cases, adjacent
text and CDATA, namespaces, long attributes, comments and processing
instructions. It samples document, root and descendant sources. This is a
regression corpus, not an exhaustive proof for arbitrary malformed DOMs.

## Library comparison

The baseline uses release/2026.08 at `e20ad58830a`. An independent Java 25
harness used the locked jars twice, first with the original dependencies and
then without Saxon and the two resolver jars.

| Path | Result and disposition |
| --- | --- |
| HAPI DSTU3 Patient with accented, escaped and supplementary characters | XML round trip byte-identical. |
| SAAJ message read | Same decoded body. Direct `SOAPMessage.writeTo` changed namespace order, quote escaping and supplementary-character references. CARLOS does not call that method to serialize its XML. Keep the JDK provider in SAAJ. |
| SAAJ input with a processing instruction | Both reject it. The JDK path raises `SOAPExceptionImpl` where the previous path raised `IllegalStateException`. Retain rejection. Check the externally visible fault separately when exercising the deployed endpoints. |
| WSS4J `XMLUtils.prettyDocumentToString` | Formatting, references and CDATA differ. No direct call in CARLOS or reference outside the defining class in the resolved WSS4J, CXF and xmlsec jars. Do not use this method for wire output. |

### CARLOS test coverage on both class paths

The baseline ran 604 targeted tests and the replacement ran 609. Both had
one failure and no errors or skips. In both runs
`SoapInboundHardeningIntegrationTest.shouldRejectOversizedChunkedSoap_withHttp413OverHttp`
received HTTP 500 instead of 413. The same result occurred when repeating that
class alone with the original dependencies. This migration leaves the transport
status mapping and test expectation unchanged.

Maven recompiled the changed files for the replacement. The Surefire class paths
for `XmlSerializationUnitTest` differ by exactly the three removed jars.
The following checks exercise application behavior. They do not assert byte
equality of entire signed requests or PDF files containing timestamps.

| Area | Checks |
| --- | --- |
| Ontario EDT and HCV | `EdtClientBuilderTransportUnitTest` uses a local HTTPS peer, signed requests, encrypted SOAP responses and MTOM attachments. Also ran the production crypto configuration and WSS4J interceptor tests. |
| OLIS | `OlisHl7AndSoapUnitTest` covers in-memory SOAP signing. `XmlSerializationUnitTest` pins namespaced UTF-8 output. The offline OLIS conformance harness also exercises the response path. |
| FHIR | DSTU3 message builder, JSON compatibility and R4 profile validation in `FhirR4ConformanceAndO19RegressionUnitTest`. |
| Reports | `HtmlPdfRenderServiceUnitTest`, SVG text, clinical form Jasper rendering Jasper exporter compatibility and the Ontario MOH report stylesheet. |
| SOAP | `PublishedWsdlContractUnitTest` compares generated contracts to all 13 published WSDLs. Local CXF endpoint tests cover Allergy, Booking, Demographic, LabUpload, Measurement, Prescription, Prevention, Program, Provider, Schedule and SystemInfo. Separate shared tests cover authentication, fault mapping, access rules and transport. |
| Configuration | Struts global configuration and action class references, startup listener and clinical startup coordinator tests. |

Deployment coverage remains open. The local endpoint tests do not fetch each
live `?wsdl`, exercise Login and Document through a deployed service, or repeat
every WS-Security failure and the SAAJ rejection against each endpoint. A full
CARLOS startup with the development database and Tomcat is also outstanding.
