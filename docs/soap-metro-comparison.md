<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Can Metro replace CXF SOAP in CARLOS?

**Keep CXF for SOAP and REST.** The Metro 4.0.5 trial published all 13 services and dispatched all 76 operations. It also changed faults, lost XML profile handling and could not use the current Ontario client configuration. A migration would require maintaining new request, serialization and transport code. The risk extends beyond WSDL publication.

For [#7432](https://github.com/carlos-emr/carlos/issues/7432), keep the change inside CXF's WSDL provider. The [EasyWSDL adapter](soap-wsdl-provider.md) preserved every measured interaction. It still takes the JSR 110 API from wsdl4j and requires about 1,400 lines of translation and layout code. Neither trial is ready to ship. Before choosing a provider, record an approved API source and development process, then compare maintenance costs against a focused independent provider. Keep the existing dependencies and fixtures until a replacement passes the release checks.

## What callers observed

The control used CXF 4.1.9 and wsdl4j 1.6.3 from the packaged WAR. The other JVMs used the same application classes and HTTP client. Each replay sent 106 synthetic requests through embedded Tomcat 11 on loopback. CXF with EasyWSDL matched the control in every column. The table shows the Metro SOAP trial with CXF still serving REST.

| Requests | HTTP status | Dispatch or rejection | Exact body | Selected headers | Normalized XML |
| --- | ---: | ---: | ---: | ---: | ---: |
| WSDL downloads | 13/13 | 13/13 | 0/13 | 0/13 | 13/13 |
| Successful SOAP calls | 76/76 | 76/76 | 0/76 | 0/76 | 76/76 |
| SOAP faults | 8/8 | 8/8 | 0/8 | 0/8 | 2/8 |
| Anonymous REST requests | 3/3 | 3/3 | 3/3 | 3/3 | — |
| XML profiles on `isAlive` | 5/6 | 5/6 | 0/6 | 0/6 | 5/6 |

Dispatch checks require exactly the expected service and method or zero calls for a rejection, WSDL or anonymous REST request. WSDL comparisons check the advertised endpoint and replace only the ephemeral server authority. The header check compares the literal values of `Content-Type`, `X-Carlos-XML-Profile` and `Vary`. Normalized XML helps explain differences. Only exact bytes count toward acceptance.

- Metro adds a version comment to WSDLs and changes serialization, including SOAP envelope prefixes and XML declarations. The WSDL content type differs only in the case of the charset name.
- The fixture handler reproduces the missing and incorrect credential statuses and both rejections. The other four rejections change fault content. For malformed XML, Metro returns a server fault containing parser details where CXF returns a generic client fault. Both declared login faults add a `message` element in the detail.
- CXF's interceptors attach the profile and cache variation headers on SOAP responses, including faults. The Metro trial omits them. An unknown profile reaches the synthetic method and returns HTTP 200. CXF rejects it with HTTP 400 before dispatch. Testing five supported profiles on a string response cannot establish compatibility for dates, characters or legacy drug orders.

## Integration and maintenance costs

[MetroServer](../scripts/ci/wsdl/metro/MetroServer.java) reads the published endpoints from `spring_ws.xml`, maps exact SOAP paths ahead of CXF's REST servlet, uses the existing WSDLs, enables inbound schema validation and invokes Spring-registered test doubles. [FixtureTokenHandler](../scripts/ci/wsdl/metro/FixtureTokenHandler.java) validates the single synthetic UsernameToken with WSS4J. Production account lookup, auditing and clinical methods are outside this experiment. One resource per REST server checks anonymous access.

Loading the endpoint classes without CXF SOAP required isolating five direct fault constructors in [SoapServiceFaults](../src/main/java/io/github/carlos_emr/carlos/webserv/SoapServiceFaults.java). Production still throws the same CXF faults with the same codes, messages and causes. Running those clinical error paths on Metro would require a separate implementation.

[OntarioClients](../scripts/ci/wsdl/metro/OntarioClients.java) checks local client construction only. No Ministry service is contacted.

- **EDT and HCV** use CXF's class and address proxy builder. Metro's equivalent attempt with a service interface and address fails for lack of WSDL metadata. The archived WSDLs construct one EDT port and two HCV ports, with warnings about unrecognized policy assertions. This leaves signing, encryption, attachments and rejection handling unverified on Metro.
- **OLIS** receives a Metro `SOAPMessageDispatch`. [CxfOlisSoapClient](../src/main/java/io/github/carlos_emr/carlos/integration/olis/soap/CxfOlisSoapClient.java) requires CXF's `DispatchImpl` and `HTTPConduit` to configure mutual TLS, timeouts and response size limits. Preserving those controls requires a transport implementation and local peer tests.

The Metro trial removes 10 CXF modules and wsdl4j and adds 10 runtime JARs. It retains CXF REST, shared JAXB and WSS4J libraries. The roughly 230 lines of server and token handler code cover only the synthetic path. They omit the missing compatibility and client work, so their size cannot establish a maintenance advantage.

One JDK 25 run measured the following values. Startup includes the test harness. Requests ran sequentially in separate JVMs with a 2 GiB heap limit. JVM warmup, caching and garbage collection were uncontrolled. Use these figures only to reproduce the experiment.

| Runtime | Startup | 76 SOAP calls | Used heap after replay |
| --- | ---: | ---: | ---: |
| CXF with wsdl4j | 10.2 s | 5.0 s | 101 MiB |
| CXF with EasyWSDL | 13.4 s | 4.2 s | 112 MiB |
| Metro with CXF REST | 12.6 s | 3.8 s | 69 MiB |

## Reproduce and inspect

Use Linux, Bash, Python 3.11 or newer, JDK 25 and the project's Maven settings. From a clean checkout, build a single fresh WAR with compiled tests. The first command also runs the existing CXF provider and local Ontario transport suites. Both scripts accept Maven options such as `-s path/to/settings.xml`.

```sh
scripts/ci/wsdl/run.sh
scripts/ci/wsdl/metro/run.sh --report-only
python3 -B scripts/ci/wsdl/metro/test_compare.py
```

The [runner](../scripts/ci/wsdl/metro/run.sh) prints the comparison directory under `target/metro/`. Inspect `libraries.txt`, the JVM logs and each provider's `cases.tsv` and response bodies. The `easy/` and `trial/` directories contain `comparison.tsv` for EasyWSDL and Metro respectively. The temporary classpaths are deleted on exit. The application POM, WAR and frozen responses stay unchanged.

Omit `--report-only` to fail on any Metro HTTP mismatch. The current trial fails this check. Both modes fail on an invalid control, an EasyWSDL regression or an incomplete run. The offline Ontario observations require separate review. An HTTP pass alone cannot qualify a provider for release.
