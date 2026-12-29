# CDS uses JDK XML parsing and validation

CARLOS's streaming CDS importer uses supported JDK DOM, SAX and JAXP schema APIs.
No standalone Xerces JAR or repackaged Xerces artifact is required. This addresses
[#5464](https://github.com/carlos-emr/carlos/issues/5464).

## Fixing the CDS implementation

The CDS format does not require Xerces. The previous importer used its `XSModel`,
grammar-pool and simple-type facet interfaces to classify values before validation.
That coupling also brought service registrations that could replace application
XML providers. Standard JAXP exposes validation and type information, but not the
compiled grammar/facet model that implementation used.

`CdsSchemaModel` now reads classification metadata from the **same hash-pinned
local XSD bytes** used by the JDK validator. It records element/attribute types,
namespace-qualified names, inherited whitespace/facet categories and identity
semantics. It handles the constructs present in the pinned CDS schemas and fails
closed on unsupported constructs. It is not an alternative XSD validator: the JDK
still checks structure, derivation, lexical values, identity constraints, fixed
values and all schema restrictions.

`CdsSchemaTypeCursor` walks this immutable model with state bounded by XML depth.
The streaming parser preserves original source values while sending the validator
bounded witnesses only for types whose metadata proves that treatment safe.
Patterns/enumerations and intrinsic string-derived types retain their real lexical
validation. Existing limits for values, XML names, diagnostics, identity state,
attachments and disk use remain enforced. Invalid placements and `xsi:type`
overrides remain subject to the JDK validator; classification also stays bounded
while that invalid input is processed.

The JDK's PSVI augmentation is disabled to avoid accumulating ancestor error
contexts. Tests independently enable PSVI and compare the JDK validator's type
information with the owned metadata across the clinical fixtures and invalid-input
contexts. No JDK internal classes, reflection into `java.xml`, or module exports
are required.

## Security and dependency boundaries

CDS explicitly selects `SAXParserFactory.newDefaultInstance()` and
`SchemaFactory.newDefaultInstance()`. DTDs and external entities are disabled;
external DTD/schema access is denied. The schema resolver accepts only the expected
local, hash-verified datatype schema. Metadata DOM construction also rejects DTDs
and external resources. Each reader sets finite JDK name, depth and per-element
attribute ceilings just above its configured CDS limits so CDS can classify the first
boundary violation. The attribute ceiling covers CDS's 128 ordinary attributes plus
the configured namespace aliases, because the JDK also counts `xmlns` declarations.

The JDK also counts every predefined reference (`&amp;`, `&lt;`, `&gt;`, `&quot;`,
`&apos;`) in the document against `jdk.xml.maxGeneralEntitySizeLimit` and
`jdk.xml.totalEntitySizeLimit`. JDK 25 sets both to 100,000 by default
(`$JAVA_HOME/conf/jaxp.properties`). Ordinary escaped clinical text crosses that
threshold in large exports, and the parser would refuse the file part way through.
CDS readers therefore set both counters to `0` (no limit). This is safe only because
the same readers refuse any DOCTYPE: without a DTD the only entities are those five
one-character references, which cannot expand, and their number grows only with
the source, which is read as a stream. No finite `int` ceiling fits every permitted source size.
Runtime identity already hashes the JDK module image,
covering the XML implementation along with the existing runtime compatibility
checks for prepared imports.

Maven Enforcer rejects `xerces:xercesImpl`, the former CARLOS `xercesImpl-cds`
artifact, `xerces:xmlParserAPIs`, `xml-apis:xml-apis` and `xalan:serializer`, including transitive paths.
Classpath regressions check that standalone Xerces classes are absent and ordinary
DOM/SAX/schema/datatype/DOM Load-Save discovery uses JDK implementations.
JAXP transformations use the JDK provider and CARLOS serializes stored and
transmitted DOMs with [DomXml](dom-serialization.md).

Ordinary StAX input, output and event factory discovery selects Aalto XML 1.4.0.
JasperReports uses its native StAX2 writer via Jackson XML to write report
designs. Keep the BSD-licensed `org.codehaus.woodstox:stax2-api:4.3.2` API.
Maven Enforcer bans the separate Woodstox implementation.

For inbound REST and SOAP documents, `BoundedXmlInputFactory` explicitly calls
`XMLInputFactory.newDefaultFactory()` to select the Java 25 reader from `java.xml`.
SOAP uses this reader for the 32 KiB authentication prefix, the complete
preflight and SAAJ replay. All three use the same parsed HTTP charset or
fall back to XML encoding detection. OLIS checks each bounded reply with
the same factory before replaying its bytes to the DOM reader.
It refuses XML 1.1: Java misses the end of a 1.1 CDATA section after `]]]>`
(JDK-8343885), which misreads the text and lets an oversized attribute past the
early size check. HRM files use a different reader and are not affected.
It denies DTDs and external entities and enforces depth 100, 500 attributes per
element (including namespace declarations), 10,000 direct children per element,
50,000 elements per document and 65,536 UTF-16 code units per attribute value.
The contiguous text limit and the decoded document limit are each 67,108,864
UTF-16 code units. The document count includes markup and whitespace. Byte
limits apply separately at the transport layer. See the [packaged provider
checks](soap-wsdl-provider.md) for classpath verification. Keep the supported
JDK patched and configure limits explicitly when adding a parser.

On Java 25, both `DOMImplementationRegistry` lookups (`LS` and `LS 3.0`) return
an implementation whose `createLSSerializer()` creates a serializer in the
`java.xml` module. `XmlUtils.writeNode` and HAPI HL7 v2 use the public DOM
Load and Save API without a standalone `xalan:serializer` dependency or a
provider override. The WAR check rejects classes under `org/apache/xml/serializer/`.
Check shared Tomcat libraries and site extensions separately when deploying.

Outside CDS, the shared `XmlUtils` DOM/SAX/schema factories already selected the JDK
implementation explicitly. Code that still uses default discovery (for example a library calling
`DocumentBuilderFactory.newInstance()`; the CARLOS XML tree parser,
`XmlUtils.createSecureXmlTreeParser()`, takes the JDK parser explicitly)
previously reached Xerces and now reaches the JDK, so it also inherits the JDK's
`jaxp.properties` limits: 100,000 predefined references per document, 200 attributes
per element and element depth 100. The bundled data files the JDK parser reads (for example
the ODB formulary extract) are far below those limits.

Not every default-discovery caller reads small bundled files, and a library can be one
without saying so. Flying Saucer's string loader (`ITextRenderer.setDocumentFromString`)
calls `SAXParserFactory.newInstance()`, and the HTML-to-PDF service used it for every
form, HRM report, Messenger message and letter it prints: clinical documents of any
size. Under the JDK's limits a document nested more than about 98 levels lost its
layout, tables and images (the service fell back to plain text), and one with more than
100,000 escaped `&`, `<` and `>` did not print at all. The service now parses that XHTML
itself (`XhtmlDom`, `DocumentBuilderFactory.newDefaultInstance()`), refuses any document
type, and states finite limits of its own; see "XML limits" in
[`html-pdf-rendering.md`](html-pdf-rendering.md). A caller that must accept larger input
should likewise set its own limits beside the parse, as the CDS readers do, and a
library that parses on the caller's behalf should be given a document, not a string.

## Verification

Run the provider and metadata regressions alongside the CDS parser, specification
crosswalk, correction, identity, diagnostics and large-input suites. The large-input
tier uses fresh 64 MiB JVMs with source/payload sizes larger than heap. Verify the
real packaged WAR classpath, native CDS contracts and installed scaling/20 GiB,
ZIP64 and disk-failure profiles before release. Clinical fields, names, descriptor
types, whitespace rules and value hashes must remain consistent.

## Research sources

- [OpenJDK DocumentBuilderFactory](https://github.com/openjdk/jdk/blob/jdk-25-ga/src/java.xml/share/classes/javax/xml/parsers/DocumentBuilderFactory.java):
  provider lookup versus explicit built-in factory selection.
- [JAXP TypeInfoProvider](https://github.com/openjdk/jdk/blob/jdk-25-ga/src/java.xml/share/classes/javax/xml/validation/TypeInfoProvider.java):
  supported validator type information; it does not expose an XSModel/facet tree.
- [Maven Central Xerces metadata](https://repo.maven.apache.org/maven2/xerces/xercesImpl/maven-metadata.xml):
  standalone 2.12.2 remains the latest published version, dated January 2022.
  Release age alone is not evidence of a new vulnerability.
