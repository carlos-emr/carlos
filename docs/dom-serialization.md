<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-License-Identifier: AGPL-3.0-or-later
-->

# CARLOS DOM serialization

[Issue #7429](https://github.com/carlos-emr/carlos/issues/7429) removes Saxon-HE for
licensing reasons. The JDK supplies JAXP transformations, including the default
selected by libraries. Use `XmlUtils.createSecureTransformerFactory()` for a
transformer with external access disabled. For the CARLOS wire format use
`DomXml.serialize(node, indent)` for a string and `DomXml.utf8(node, indent)` for
bytes. Both complete serialization before returning. Serialization and open
failures leave existing targets untouched. The writer cleans up partial writes,
and the staging caller removes its temporary file even if serialization fails.

The format covers XML documents and element subtrees. It preserves inherited
namespace declarations, attribute order, empty text nodes, comments and processing
instructions. CDATA writes as escaped text. Antenatal saves use three spaces per
level, align wrapped attributes, and respect mixed content and `xml:space`.
An XML 1.1 prefix undeclaration removes the inherited binding from the
subtree. The XML 1.0 output omits the undeclaration. Default namespace
resets (`xmlns=""`) remain valid and are preserved.
The serializer refuses DTDs, entity references, unprefixed namespaced attributes,
other node types outside this contract and unqualified HTML roots. CARLOS uses secure parsers
that reject DTDs, and none of the callers requests HTML output. The unused
two-argument `UtilXML.toXML` overload that emitted a system doctype was removed.

The immunization schedule serializes each child of a row comment separately.
A legacy `<html>` child therefore becomes a serialization root. An XML
namespace such as `urn:medical` keeps that child editable as XML. The serializer
uses the effective namespace, including the implicit `xml` prefix and explicit
declarations on a DOM parsed without namespace awareness. A reset to `xmlns=""` selects bare HTML, which
remains read-only.

For a lowercase `html` root in the XHTML namespace, the serializer supports
text and inline `b`, `br`, `em`, `i`, `span`, `strong`, `sub`, `sup` and `u` elements.
Empty XHTML line breaks use `<br />`. Other empty elements have explicit end
tags. The schedule uses compact output. Indented XHTML refuses multiline
text and text over 80 UTF-16 units because the old provider reflows it.
If a comment cannot be represented in the edit field, the page displays its text read-only.
The save action checks the stored comment again and preserves its XML even
if an older page submits an empty value.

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
- Surrogate handling is local to each text node, CDATA section or attribute.
  With no high surrogate, a stray low surrogate survives in a Java string.
  With a high surrogate anywhere in the value, the legacy serializer groups
  each surrogate with the next UTF-16 unit, even when a group starts with a
  stray low surrogate. For example, `😀\uDC00a` becomes U+1F600 followed by
  U+102461 in both string and UTF-8 output. A high surrogate in a neighboring
  node does not trigger this conversion.
- Attributes use the combined code points. Compact text can retain its original
  units when the group count equals the high-surrogate count and no character
  outside a group needs escaping. A character that needs escaping elsewhere
  in the same value triggers conversion of every group. For example, in
  `\uD800&&` the second ampersand triggers conversion of the first two units
  to U+2426. Both serializers write U+2426 followed by `&amp;` in compact
  strings and UTF-8 archives.
- Indented text rejects unmatched high surrogates even where
  `xml:space="preserve"` suppresses indentation. Comments and processing
  instructions reject them in both modes. Incomplete groups, too few groups
  and out-of-range conversions fail with `TransformerException`. UTF-8
  encoding rejects any unpaired surrogate left in the result.

### Approved exception for malformed text

For [#7429](https://github.com/carlos-emr/carlos/issues/7429), the maintainer
approved one change in compact Java string output. When the grouping rules
above leave an unpaired high surrogate in the string, Saxon 11.6 copies the
next character literally. CARLOS keeps the high surrogate and applies the
usual text rules to the next character. For example, the ampersand in
`\uD800&` becomes `&amp;`.

| Character immediately after the unpaired high surrogate | CARLOS compact string |
| --- | --- |
| `&`, `<`, `>` | `&amp;`, `&lt;`, `&gt;` |
| CR | `&#xD;` |
| Other C0 controls except NUL, TAB and LF, C1 controls including DEL, and U+2028 | Lowercase hexadecimal reference |
| NUL | Omitted and toggles literal output as described above |

The string still contains invalid UTF-16. In these cases both implementations
reject UTF-8 output and indented text. Attribute handling is unchanged.
Well-formed input cannot contain an unpaired surrogate.

### Additional malformed sequences

Normal escaping also applies when malformed surrogate groups put a markup
character after a low surrogate. For example, with `\uD800😀&` in a single
text node, Saxon returns a literal ampersand in the compact Java string.
CARLOS writes `&amp;`. Both reject UTF-8 output. This case extends beyond
the single high surrogate examples above.

## Reproducing the comparison

The first commit pins the release helpers' output before changing production
code. The ordinary tests require the JDK provider. The standalone comparison
uses an isolated loader with the platform loader as parent. It requires only
the old jars from the Maven cache, never a dependency or a test class path
entry in CARLOS. From a checkout built with JDK 25, run

```sh
mvn dependency:get -Dartifact=net.sf.saxon:Saxon-HE:11.6
java -cp target/classes scripts/CompareDomXml.java "$HOME/.m2/repository" 50000
```

Supply the actual local repository directory if Maven uses a different one.
The final argument sets the number of documents per seed (default 10,000).
With seeds 7429 and 202608, 50,000 documents per seed, both indentation settings
and both character and UTF-8 results, the extended run on JDK 25.0.3 produced
**400,000 comparisons and zero differences**. It compares bytes directly,
strings by UTF-16 value and refusals by whether serialization failed.
The corpus mixes parsed namespace-aware and namespace-unaware input, constructed
DOMs, leaf and mixed content, controls, malformed surrogate cases, adjacent
text and CDATA, namespaces, long attributes, comments and processing
instructions. It samples document, root and descendant sources. This is a
regression corpus, not an exhaustive proof for arbitrary malformed DOMs.

The same run matched all **400 fixed comparisons** outside the seeded
corpus. They cover 11 values in six contexts (attributes, text, CDATA,
comments, processing instructions and preserved text), plus XML 1.1
prefix undeclarations in documents and subtrees with both parser modes,
and namespaced `html` elements as both nested markup and standalone sources.

The comparison separately pins both complete compact strings for the nine
approved examples and the additional malformed sequence above. The run
reproduced all ten expected string differences and 30 matching refusals
across indented strings and both UTF-8 modes. An unexpected difference
or a change to either pinned result fails the run.

## Library comparison

The following results describe the original CXF-based release. The release
branch subsequently moved to Metro. Metro already limits the HTTP entity
before reading the SOAP part. The current transport test checks both fixed
and chunked replies containing supplementary characters, at the byte limit
and one byte above it.

### Original release comparison

The baseline uses release/2026.08 at `e20ad58830a`. An independent Java 25
harness used the locked jars twice, first with the original dependencies and
then without Saxon and the two resolver jars.

| Path | Result and disposition |
| --- | --- |
| HAPI DSTU3 Patient with accented, escaped and supplementary characters | XML round trip byte-identical. |
| SAAJ message read | Same decoded body. Direct `SOAPMessage.writeTo` changed namespace order, quote escaping and supplementary-character references. A four-byte UTF-8 character can expand to a nine-byte reference and push a valid OLIS reply over its byte limit. CXF enforces the limit on the inbound stream and the client reads the SAAJ envelope directly. The separate raw-byte parser still checks its input size before parsing. |
| SAAJ input with a processing instruction | Both reject it. The JDK path raises `SOAPExceptionImpl` where the previous path raised `IllegalStateException`. Retain rejection. Check the externally visible fault separately when exercising the deployed endpoints. |
| WSS4J `XMLUtils.prettyDocumentToString` | Formatting, references and CDATA differ. No direct call in CARLOS or reference outside the defining class in the resolved WSS4J, CXF and xmlsec jars. Do not use this method for wire output. |

### CARLOS test coverage on both class paths

The initial baseline ran 604 targeted tests and the replacement ran 609.
Both had one failure and no errors or skips. In both runs
`SoapInboundHardeningIntegrationTest.shouldRejectOversizedChunkedSoap_withHttp413OverHttp`
received HTTP 500 instead of 413. The same result occurred with the original
dependencies when running that class alone.

CXF's `WireTapIn` wrapped the stream guard's client fault in a server fault.
The follow-up fix restores the guard's original fault when CXF unwinds the
interceptor chain. Embedded Tomcat returned HTTP 413, a SOAP client fault and
`Connection: close` for both fixed-length and chunked oversized requests.
A chunked request at the exact limit succeeded. All 146 tests in the focused
SOAP, WSDL and XML run passed.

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

### Ubuntu 26.04 installed application

Built the CARLOS and DrugRef Debian packages with the prebuilt WAR inputs
from this branch and DrugRef 1.0.2. The install used faster zstd compression.
Both packages' uncompressed control and data archives matched the standard
`dpkg-buildpackage` output byte for byte. The test used carlos-ctl 1.5.2 and
the published Beta 11 ModSecurity backport. The maintenance branch's Debian
changelog still identifies local builds as `2026.09.0~snapshot33`.

The isolated Docker container had no systemd process. During provisioning a
temporary status check verified that the CARLOS account had no processes,
no Java or Tomcat process was running and port 18080 had no listener.
After provisioning, the package's incomplete-install marker was absent,
all 130 migrations validated and the Ontario demo database contained 3,000
synthetic patients. The test started the packaged services directly, including
Tomcat 11.0.30 on OpenJDK 25.0.5.1. This exercise does not qualify systemd policy,
boot sequencing or service restarts.

For the baseline, a separate copy of the same deployment used the original
release classes and the three removed jars. The JVM's loaded classes confirmed
Saxon on the baseline and the JDK's XSLTC factory on the replacement.
All 13 live `?wsdl` requests returned HTTP 200 on Tomcat's loopback connector
and the `SystemInfoService.isAlive` SOAP operation returned `alive`. The raw
bytes of all 14 response bodies matched across deployments. Each WSDL also
matched the published XML after parsing and canonicalization with whitespace
trimmed.

The initial Ubuntu run selected 104 classes covering XML, SOAP, WSDL, XSLT,
JAXB, Jasper, FHIR and SVG. Surefire reported 2,595 tests, one failure (the
chunked SOAP status assertion) and six skips. After the transport fix, the
same selection on the build host reported 2,597 tests, zero failures, zero
errors and six skips. The six skipped MariaDB methods expanded to eight
cases with the time-zone parameters. All eight and the 37 SOAP guard and
inbound tests passed on Ubuntu 26.04 with a dedicated MariaDB instance.

An earlier full Maven run stopped on two PDF tests because the builder lacked
HarfBuzz. After installing the font dependencies both classes passed all 18
tests. The full run did not resume.

Playwright 1.61.1 with packaged Chromium 161.0.8214.0 exercised the HTTPS
deployment. With the measurement dictionaries initialized and the CDS schema
present, application health, REST XML, report templates, fixed Jasper reports,
the antenatal review planner and CDS patient export passed the same run.
The planner saved and reopened the checked fields. The exported patient XML
validated against the CDS schema. The cleanup audit reported no residue.

The original Messenger inbox check intermittently reported blank pages after
mark-unread and unarchive. Its load-state wait could finish on the previous
document. The updated check uses `clickAndAwaitReload` to start watching for
main-frame navigation before each of the six clicks that load a new page.
Three consecutive Chromium runs against the installed replacement package
passed all 11 checks each. Each cleanup audit found no residue.

Still open are valid deployed calls to the other 12 services, the complete
WS-Security failure matrix, and the fault delivered to a client when SAAJ
rejects a request. The development container's full `make install --run-tests`
remains unverified.
