<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Testing WSDL providers with CARLOS EMR

[Issue #7432](https://github.com/carlos-emr/carlos/issues/7432) asks whether CARLOS can keep CXF and replace wsdl4j. **The tested endpoints work without the IBM implementation.** The trial uses an EasyWSDL 2.9.0 reader and writer, a CARLOS factory, mutable model and SOAP extensions. It still uses the existing `javax.wsdl` API, including the extension registry. The release WAR and Maven build still contain wsdl4j 1.6.3.

The [Metro comparison](soap-metro-comparison.md) also passed all 106 measured interactions using a CARLOS compatibility layer and CXF REST. It validates XML contracts and typed clients while preserving exact byte checks on this CXF provider path. Metro is the preferred candidate for further release qualification.

## Reproduce the comparison

Use JDK 25, the project's Maven settings, Python 3 and Bash on Linux. Run from the repository root with only one CARLOS WAR in `target`. The script accepts Maven options such as `-s path/to/settings.xml`.

```sh
scripts/ci/wsdl/run.sh
python3 -B scripts/ci/wsdl/test_providers.py
```

The [runner](../scripts/ci/wsdl/run.sh) packages the application and runs the selected Maven tests, including the unchanged `PublishedWsdlContractUnitTest`. It extracts the WAR's classes and libraries to a temporary directory. The same tests then run in two separate JVMs.

1. The control uses the WAR's provider. Test classes, test and provided dependencies and a JUnit launcher complete the test harness.
2. The trial removes the entire wsdl4j JAR from the temporary library directory. By default it uses only the original `javax/wsdl` class files from that JAR in a separate directory. To test another API, set `WSDL_API_JAR` to the absolute path of an approved API JAR. The runner packages [EasyWsdlFactory](../scripts/ci/wsdl/EasyWsdlFactory.java) and the adapter in a temporary JAR with a `META-INF/services/javax.wsdl.factory.WSDLFactory` descriptor. The trial verifies discovery without a system property override and checks for IBM classes. It runs the wire test first and checks all 13 reads and writes before the model tests can populate either set.

The [standalone POM](../scripts/ci/wsdl/pom.xml) resolves EasyWSDL independently. The trial adds EasyWSDL, EasyCommons and the BasicJAXB runtime classes. It checks that the three BasicJAXB explorer icons and legacy XMLUnit are absent. Shared libraries such as JAXB come from CARLOS. The runner deletes its temporary files on exit. It never modifies the WAR or publishes an extracted dependency.

## Baseline and results

The [fixtures](../src/test/resources/wsdl/) record `release/2026.08` at `0515b16562c` with JDK 25, Tomcat 11.0.29, CXF 4.1.9 and wsdl4j 1.6.3. The Maven run, WAR control and trial each passed 110 tests. Credentials, requests and responses are synthetic.

| Check | Results in both JVMs |
| --- | --- |
| JSR 110 linkage | [ProviderLinkage](../scripts/ci/wsdl/ProviderLinkage.java) checked 59 public types and 267 distinct member references from CXF and WSS4J. The check includes callback implementations and 24 methods exercised through seven reflective SOAP adapters for both SOAP versions. |
| WSDL model and writer | The 30 model digests and 30 ordered XML digests matched. They cover 13 published contracts, both archived Ministry WSDLs and 15 Java-generated models including EDT and HCV. The trial also checked raw output before applying the published layout. |
| HTTP GET of the 13 published WSDLs | All SHA-256 digests matched after verifying the request address and replacing the loopback authority with `http://localhost`. |
| SOAP dispatch | All 76 calls reached the expected service and method and matched the recorded HTTP status and envelope. The request keys have to equal CXF's operation set. |
| Faults | Both login faults and six rejections matched. Missing or wrong credentials, invalid numbers, wrong namespaces, unknown operations and malformed XML never reached the invoker. |
| REST access | All three anonymous requests returned the recorded HTTP 401 bodies on `/ws/rs`, `/ws/services` and `/ws/oauth`. |
| EDT and HCV | The local HTTPS fixtures exercised signing, encryption and response handling, including EDT MTOM attachments and invalid security cases. |
| OLIS | The peer required mutual TLS and verified the transmitted signature over the timestamp and SOAP body. The client handled a success, a remote fault, an oversized fixed-length success and an oversized chunked fault. Both oversized responses produced local faults without payloads. |

The embedded Tomcat server listens on an ephemeral IPv4 loopback port. It starts the SOAP endpoint definitions from `spring_ws.xml` and the three REST servers from `applicationContextREST.xml` in a focused Spring context. It checks publication of every SOAP endpoint. A synthetic invoker replaces clinical operations, one resource runs per REST server and the test substitutes account lookup and audit storage. Full database-backed deployment and Ministry conformance remain separate checks.

Review normalized WSDLs in `target/soap-wire/` on a mismatch. Compare against a separate run of the reference commit before updating any recorded digest or response. The trial never regenerates fixtures.

## Release checks

The Maven build job reports the locked wsdl4j version and the classes supplied by the test classpath and exploded WAR. To check a local build after `mvn package war:exploded`, run the following from the repository root with one WAR in `target`.

```sh
mvn dependency:build-classpath -DincludeScope=test -Dmdep.outputFile=target/wsdl-test.cp
war=(target/*.war)
python3 -B scripts/ci/wsdl/providers.py target/wsdl-test.cp "${war[0]%.war}/WEB-INF"
```

The current release reports the known legacy dependency. Adding `--require-replacement` fails the check while the lock lists wsdl4j in any scope or either classpath contains IBM classes, lacks the API or has more than one API owner.

The [installed package check](../scripts/ci/wsdl/installed.py) requests all 13 WSDLs on Tomcat's loopback connector in each disposable Ontario and BC installation. It checks the address and compares the normalized response bytes to the same frozen digests as the embedded test. It invokes no clinical operations. A separate negative test gives the Spring LoginService endpoint an invalid contract and requires context startup to fail.

## Supported profile

The [reader](../scripts/ci/wsdl/EasyWsdlReader.java) accepts resolved streams, locator inputs and WSDL 1.1 DOM documents. Direct loads are limited to published contracts and the two archived Ministry files. The reader disables EasyWSDL import fetching. Only the archived WSDLs may refer to local sibling schemas. It uses the extension registry for schemas and preserves the Ministry SOAP headers and policy XML. It rejects the tested WSDL imports, detached schema imports, invalid headers, SOAP 1.2 input extensions, unknown extensions, malformed XML and unresolved message references with `WSDLException`. The SOAP 1.2 proxy check covers linkage only.

The [writer](../scripts/ci/wsdl/EasyWsdlWriter.java) builds EasyWSDL's WSDL 1.1 JAXB types from the live model. The XML comparison preserves element order and explicit attributes, resolves QName references and ignores indentation, comments and prefix spelling. Raw serialization changes the published layout. [PublishedLayout](../scripts/ci/wsdl/PublishedLayout.java) checks the live model against the source before retaining its formatting and reproducing CXF's inline schema indentation. A changed SOAP address is carried through. An unexpected operation change fails. Explicit parameter ordering, `wsdl:required` on SOAP extensions and namespace or encoding attributes on SOAP faults are outside the supported profile. The writer rejects them with `WSDLException` even when the layout would hide a change. The trial also round-trips byte and character streams.

For the Ministry snapshots only, the input comparison allows the model's message and port maps to reorder entries. The frozen writer digests independently pin the output order. Generated and Ministry documents use no layout template.

## Decision before a dependency change

**Keep this provider isolated pending review.** About 1,400 lines implement the factory, mutable model, SOAP extensions, translation and layout for the tested profile alone. This already duplicates much of a WSDL provider and depends on EasyWSDL implementation classes. A smaller maintenance burden than an independent provider has yet to be demonstrated.

1. Record the decision on permissible API sources, development process and test references. Review the [licensing notes](../NOTICE.md#scripts), decide who would maintain the provider and compare the cost of maintaining both models with a focused independent implementation.
2. If a replacement is approved, run the comparison with the approved API. Qualify the full Spring application, packaged WAR and Ontario integrations. Repeat the linkage, model and wire checks on every CXF or EasyWSDL upgrade.
3. At cutover, exclude and ban wsdl4j in every Maven scope and refresh the dependency lock. Use the [inventory](../scripts/ci/wsdl/providers.py) in `--require-replacement` mode on the release WAR and test classpath. It rejects legacy implementation classes and missing, split or duplicate API providers. Keep the frozen fixtures and remove the temporary control dependency from the test workflow.
