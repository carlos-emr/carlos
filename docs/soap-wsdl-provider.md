# Testing WSDL providers with CARLOS

[Issue #7432](https://github.com/carlos-emr/carlos/issues/7432) asks whether CARLOS can keep CXF and replace wsdl4j. The trial shows that EasyWSDL 2.9.0 can read and write the 13 published contracts through a translation layer. **Keep the trial isolated.** The existing provider still supplies the JSR 110 API, mutable model, factory and extension registry. Removing it from this build would break CXF.

## Reproduce the comparison

Use JDK 25, the project's Maven settings, Python 3 and Bash on Linux. Run from the repository root and clear any stale WARs from `target`. The script packages CARLOS and accepts Maven options such as `-s path/to/settings.xml`.

```sh
scripts/ci/wsdl/run.sh
python3 -B scripts/ci/wsdl/test_providers.py
```

The script runs the selected Maven tests, including the unchanged `PublishedWsdlContractUnitTest`, and extracts `WEB-INF/classes` and `WEB-INF/lib` from the WAR. It adds test classes and Maven's test and provided scopes for the harness. Separate JVMs run the current provider and the trial against the same fixtures. Only the second JVM receives the EasyWSDL libraries from the standalone [probe POM](../scripts/ci/wsdl/pom.xml). Shared libraries such as JAXB come from the application.

The server uses embedded Tomcat on an ephemeral IPv4 loopback port. It publishes the production SOAP classes and contracts from `spring_ws.xml` with a synthetic invoker. It also starts the three Spring REST server definitions with their providers, interceptors and one resource each. The test replaces the account lookup and database audit sink. It exercises routing and serialization without running clinical methods, loading the full database-backed application or contacting a Ministry system.

## Baseline and results

The [fixtures](../src/test/resources/wsdl/) record `release/2026.08` at `0515b16562c` with JDK 25, Tomcat 11.0.29, CXF 4.1.9 and wsdl4j 1.6.3. All credentials, inputs and responses are synthetic.

| Check | Observed result |
| --- | --- |
| HTTP GET of the 13 published WSDLs | Both runs matched all SHA-256 digests after checking the request address and replacing the loopback authority with `http://localhost`. |
| SOAP dispatch | Both runs dispatched all 76 calls to their expected service and method and matched each HTTP status and envelope. The request keys must equal CXF's operation set. |
| Faults | Both login faults and six rejections matched. Missing or wrong credentials, invalid numbers, wrong namespaces, unknown operations and malformed XML never reached the invoker. |
| REST access | All three anonymous requests returned the recorded HTTP 401 bodies on `/ws/rs`, `/ws/services` and `/ws/oauth`. |
| Raw writer | Ordered XML matched the current provider on 13 published models and 15 Java-generated models, including EDT and HCV. This comparison resolves QName values, ignores prefix spelling, comments and formatting, and retains explicit attributes. |
| Ontario clients | The trial built EDT and HCV proxies on the adapter bus. The existing Maven transport suite exercises signed and encrypted traffic and MTOM against a local peer with the current provider. The OLIS fixture ran with both configurations. |

The OLIS peer requires a client certificate and verifies the received XML signature over the timestamp and SOAP body on all four requests. It returns a normal response, a remote `Client` fault, an oversized fixed-length success and an oversized chunked fault. CXF maps both oversized replies to a local `Server` fault with no payload. The test redirects only a synthetic endpoint in the test thread and uses ephemeral keys.

Review normalized WSDLs in `target/soap-wire/` on a mismatch. Compare against a separate run of the reference commit before updating any recorded digest or response. The trial never regenerates fixtures.

## What the adapter covers

The [manager](../scripts/ci/wsdl/EasyWsdlManager.java) restricts loading to published classpath paths. It parses a hardened DOM with document imports disabled, resolves references to shared model objects, and sends the inline schema through CXF's extension registry. It compares the reconstructed XML with the input before returning a definition.

The [writer](../scripts/ci/wsdl/EasyWsdlWriter.java) walks the live model and uses EasyWSDL's WSDL 1.1 JAXB types. Raw EasyWSDL serialization changes prefixes and formatting. For published documents, [PublishedLayout](../scripts/ci/wsdl/PublishedLayout.java) checks the full ordered model before using the source document's layout and reproducing the existing inline schema indentation. A changed SOAP address is carried through. An unexpected operation change fails. CXF performs the final address rewrite. The Java-generated comparison runs without a layout template.

Both archived Ministry WSDLs use imported schemas. The trial rejects them explicitly, as it does the tested header, SOAP 1.2 extension, unknown extension, import and unresolved message cases. Building the Java clients succeeds independently of reading those snapshots.

## Decision before a dependency change

The two translations and formatting checks already take about 700 lines for one restricted profile. They rely on EasyWSDL's generated implementation classes and CXF's registry behavior. A full provider would also need the JSR 110 surface, mutable model, callbacks, locators, extension handling and additional writer entry points. This trial gives no evidence that maintaining all of those pieces would cost less than an independent provider.

1. Record counsel's decision about the existing distribution, permissible API sources, development process and test references. Review the [licensing notes](../NOTICE.md#scripts) and decide who would maintain a provider.
2. If a replacement is required and permitted, evaluate the complete implementation without wsdl4j. Check API linkage and supported semantics, both Ministry snapshots, full Spring startup and deployment of the unmodified WAR. Repeat the wire and Ontario qualification on every CXF or EasyWSDL upgrade.
3. At cutover, exclude and ban wsdl4j in every Maven scope and refresh the dependency lock. The [inventory](../scripts/ci/wsdl/providers.py) currently reports the existing provider in the test classpath and WAR. Its `--require-replacement` mode rejects legacy implementation classes and missing, split or duplicate API providers. Add that mode to the release build alongside full linkage checks. Keep frozen tests independent of the old provider.
