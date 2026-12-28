<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# SOAP provider and release checks

[CARLOS uses Metro and Spring WebMVC](soap-metro-comparison.md) for the web service routes. Metro reads the published CARLOS WSDLs and the two packaged Ontario WSDLs directly. The temporary EasyWSDL adapter and its JSR 110 compatibility API have been removed. `MetroSoapServlet` dispatches directly through Metro's `HttpAdapter` and `WSHTTPConnection` rather than `ServletAdapter`, so `org.glassfish.ha:ha-api` (EPL-2.0 / GPL-2.0+CPE) is excluded from `jaxws-rt`.

Maven Enforcer rejects CXF, wsdl4j, legacy javax.wsdl, `org.glassfish.ha:*`, Jersey, HK2, `jakarta.ws.rs` and `jackson-jakarta-rs`. The release build checks the dependency lock and trusted Maven checksums. [The WAR check](../scripts/ci/check_service_war.py) examines class entries inside packaged libraries, including renamed JARs and multi-release classes, and rejects `org/glassfish/ha/`, Jersey, HK2, `jakarta/ws/rs/`, `jackson-jakarta-rs`, CXF and wsdl4j. It also compares all 12 packaged Ontario metadata files with the repository snapshots. [The provider inventory](../scripts/ci/wsdl/providers.py) requires a single Metro provider and Spring WebMVC `DispatcherServlet` on each of the test and release classpaths and rejects retired or excluded providers (including `org.glassfish.ha`, Jersey, HK2 and JAX-RS) in either.

Run the full gate with `bash scripts/ci/wsdl/run.sh`. To inspect a built WAR and compiled tests independently, use the following commands from the checkout root.

```bash
war=(target/*.war)
test "${#war[@]}" -eq 1
python3 -B scripts/ci/check_service_war.py "${war[0]}"
mvn -B -ntp dependency:build-classpath -DincludeScope=test -Dmdep.outputFile=target/wsdl-test.cp
python3 -B scripts/ci/wsdl/providers.py target/wsdl-test.cp "${war[0]%.war}/WEB-INF"
```

The installed-package smoke check fetches all 13 WSDLs directly from the disposable Tomcat instance. It checks the advertised address and compares the XML against the published files. The [compatibility guide](soap-metro-comparison.md) describes HTTP replay, generated clients, schema checks and the limits of offline Ontario testing.
