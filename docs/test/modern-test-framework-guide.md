<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  Modifications by CARLOS Contributors, 2026.
-->

# CARLOS EMR Modern Test Framework Guide

## Overview

CARLOS EMR has a single test suite built on JUnit Jupiter, living entirely under
`src/test/`. It was introduced alongside the legacy JUnit 4 tests in a parallel
`src/test-modern/` tree; that migration is finished — the JUnit 4 suite has been removed
and `src/test-modern/` was collapsed into `src/test/`. This guide covers how to develop
tests against the current framework.

**Status**: ✅ Production Ready

## Current Test Results

Run the suite for a current count — a tally recorded here only goes stale:

```bash
mvn test                       # everything
mvn test -Dgroups="unit"       # fast, no database
mvn test -Dgroups="integration"
```

Worked examples to read: `DemographicManagerUnitTest` (117 tests across 18 `@Nested`
classes) for the manager unit-test pattern, and the `TicklerDao*IntegrationTest` family
for splitting a DAO's integration tests by operation type.

## Quick Start

### Running Tests

```bash
# Run all tests
mvn test
make install --run-tests

# Run a specific test class
mvn test -Dtest=TicklerDaoFindIntegrationTest
```

### Writing Your First Test

```java
package io.github.carlos_emr.carlos.your.domain;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;

@DisplayName("Your Component Integration Tests")
@Tag("integration")
public class YourComponentIntegrationTest extends CarlosTestBase {

    @Test
    @DisplayName("should perform expected behavior when condition met")
    void shouldPerformExpectedBehavior_whenConditionMet() {
        // Given
        Entity entity = createTestEntity();

        // When
        Result result = yourService.process(entity);

        // Then
        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo("SUCCESS");
    }
}
```

## Architecture

### Directory Structure

```
src/test/
├── java/io/github/carlos_emr/carlos/
│   ├── test/
│   │   ├── base/              # Base test classes
│   │   │   ├── CarlosTestBase.java
│   │   │   ├── CarlosDaoTestBase.java
│   │   │   └── CarlosWebTestBase.java
│   │   ├── unit/              # Unit test infrastructure
│   │   │   └── CarlosUnitTestBase.java
│   │   ├── builders/          # Test data builders
│   │   ├── logging/           # LogCapture, for Log4j2 assertions
│   │   ├── mocks/             # Mock implementations
│   │   │   └── MockSecurityInfoManager.java
│   │   ├── support/           # Shared test support
│   │   ├── web/               # JspRenderServer, which draws a JSP for a test
│   │   ├── examples/          # Example tests
│   │   └── simple/            # Framework validation tests
│   ├── app/mvc/               # Page servlet and its tools: PageServletFixture, PageRoutes, PageTomcat
│   └── <domain>/              # Per-domain tests, mirroring the main tree
│       └── tickler/
│           ├── dao/           # Split by operation type
│           │   ├── TicklerDaoFindIntegrationTest.java
│           │   ├── TicklerDaoQueryIntegrationTest.java
│           │   ├── TicklerDaoAggregateIntegrationTest.java
│           │   ├── TicklerDaoWriteIntegrationTest.java
│           │   └── TicklerDaoUnitTest.java
│           ├── manager/
│           │   └── TicklerManagerUnitTest.java
│           └── TicklerUnitTestBase.java
└── resources/
    ├── test-context-*.xml           # Spring contexts (full, mock-security, domain contexts)
    ├── test-*-context.xml           # Focused domain contexts
    ├── test.properties              # @TestPropertySource values
    └── log4j2.xml                   # Test logging config
```

### Test Types

#### Integration Tests
- Extend `CarlosTestBase` or `CarlosDaoTestBase`
- Use real Spring context with H2 in-memory database
- Test actual component interactions
- File naming: `*IntegrationTest.java`

#### Unit Tests
- Extend `CarlosUnitTestBase` or domain-specific unit base
- Mock SpringUtils and dependencies
- Test logic in isolation
- File naming: `*UnitTest.java`

#### Tests of Web Pages
A handler of a controller is an ordinary method, so a unit test with mocks is enough for what it decides.
These tools cover the rest:

- `PageServletFixture` sends a request through the real page servlet without a container: address, HTTP
  method, rights, form values, files and error answers. `getForwardedUrl()` names the page that follows.
- `CarlosWebTestBase` offers the Spring context, a mock request and session with a signed-in user, and a
  `SecurityInfoManager` that grants every right until the test takes one away with `denyPrivilege`.
- `PageRoutes` reads the recorded table of all addresses, for a test that relies on one of them.
- `PageControllerExampleTest` is an example to copy.

[Testing a page](../web-pages.md#testing-a-page) shows which tool answers which question.

## Key Components

### Base Classes

#### CarlosTestBase
Base class for all integration tests. Provides:
- Spring context initialization
- SpringUtils anti-pattern handling
- Transaction management
- Common test utilities

```java
public abstract class CarlosTestBase {
    @Autowired
    protected ApplicationContext applicationContext;

    @PersistenceContext(unitName = "testPersistenceUnit")
    protected EntityManager entityManager;

    @BeforeEach
    void setUpSpringUtils() {
        // Handles SpringUtils static initialization
    }
}
```

#### CarlosUnitTestBase
Base class for unit tests with mocked dependencies:
- MockedStatic for SpringUtils
- Mock registry management
- No Spring context required

```java
public abstract class CarlosUnitTestBase {
    protected MockedStatic<SpringUtils> springUtilsMock;
    protected Map<Class<?>, Object> mockedBeans = new HashMap<>();

    protected void registerMock(Class<?> clazz, Object mock) {
        mockedBeans.put(clazz, mock);
    }
}
```

### Configuration

#### Maven Configuration (pom.xml)
```xml
<!-- JUnit 6 with Java 25 support -->
<dependency>
    <groupId>org.junit.jupiter</groupId>
    <artifactId>junit-jupiter</artifactId>
    <version>6.1.3</version>
    <scope>test</scope>
</dependency>

<!-- Surefire configuration for ByteBuddy Java 25 compatibility -->
<plugin>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <argLine>
            -Dnet.bytebuddy.experimental=true
            --add-opens java.base/java.lang=ALL-UNNAMED
        </argLine>
    </configuration>
</plugin>
```

#### Spring Test Context
Located in `src/test/resources/`:
- `test-context-full.xml` - the context `CarlosTestBase` loads
- `test-context-mock-security.xml` - mock security configuration
- `test-minimal-context.xml` and focused domain contexts (`test-*-context.xml`, `test-context-*.xml`)

There is no test `persistence.xml`; each context builds its `EntityManagerFactory` from
`packagesToScan`, so an entity outside the scanned packages fails at runtime as
"Unknown entity" rather than at startup.

## Best Practices

### Test Naming Convention

Use BDD-style naming for clarity:

```java
// Pattern: should<Action>_<prepositionOrContext><Condition>
@Test
void shouldReturnActiveTicklers_whenDemographicNumberProvided() { }
```

### Test Organization

1. **Use @Nested classes** for logical grouping:
```java
@Nested
@DisplayName("Validation Logic")
class ValidationLogic {
    @Test
    void shouldValidateRequiredFields_whenInputMissing() { }
}

@Nested
@DisplayName("Business Operations")
class BusinessOperations {
    @Test
    void shouldPersistValidEntity_withValidInput() { }
}
```

2. **Use @Tag annotations** for test categorization:
```java
@Tag("unit")        // Fast, isolated tests
@Tag("integration") // Database/Spring context tests
@Tag("slow")        // Long-running tests
```

3. **Create domain-specific base classes** for shared setup:
```java
public abstract class TicklerTestBase extends CarlosTestBase {
    protected Tickler createTestTickler() {
        // Common test data creation
    }
}
```

### Database Testing

#### Using H2 In-Memory Database
- Configured with MySQL compatibility mode
- Schema auto-created from entities
- Transactions roll back after each test
- No cleanup required

```java
@Test
@Transactional
@Rollback
void shouldPersistAndRetrieveEntity_withRollback() {
    // Database changes are automatically rolled back
}
```

### Handling SpringUtils Anti-Pattern

The codebase uses static `SpringUtils.getBean()` calls. The framework handles this:

#### For Integration Tests
- CarlosTestBase automatically configures SpringUtils
- Real Spring beans are available

#### For Unit Tests
- CarlosUnitTestBase provides MockedStatic
- Register mocks before use:

```java
@BeforeEach
void setUp() {
    mockDao = mock(TicklerDao.class);
    registerMock(TicklerDao.class, mockDao);
}
```

## Common Patterns

### Testing DAOs

```java
public class TicklerDaoIntegrationTest extends CarlosDaoTestBase {

    private TicklerDao ticklerDao;

    @BeforeEach
    void setUp() {
        ticklerDao = SpringUtils.getBean(TicklerDao.class);
    }

    @Test
    void shouldFindActiveTicklers_forDefaultQuery() {
        // Given - setup test data
        Tickler tickler = createAndPersistTickler();

        // When - execute DAO method
        List<Tickler> results = ticklerDao.findActive();

        // Then - verify results
        assertThat(results).hasSize(1);
        assertThat(results.get(0).getId()).isEqualTo(tickler.getId());
    }
}
```

### Testing Managers/Services

```java
public class TicklerManagerUnitTest extends TicklerUnitTestBase {

    @Mock
    private TicklerDao mockDao;

    private TicklerManager manager;

    @BeforeEach
    void setUp() {
        registerMock(TicklerDao.class, mockDao);
        manager = new TicklerManagerImpl();
    }

    @Test
    void shouldValidate_beforePersisting() {
        // Test business logic with mocked dependencies
    }
}
```

## Troubleshooting

### Common Issues

#### SpringUtils.getBean() returns null
- Ensure test extends CarlosTestBase
- Check Spring context configuration
- Verify bean is defined in test context

#### ByteBuddy Java 25 errors
- Verify `-Dnet.bytebuddy.experimental=true` in Maven config
- Update to Mockito 5.8.0 or later

#### Static initialization failures
- Mock dependencies before creating static mocks
- Example: Mock OscarLogDao before mocking LogAction

#### Test not running
- Verify `@Test` annotation present
- Check the class matches a surefire `<include>` pattern in `pom.xml` — that list is an
  **allowlist**, so a non-matching class is skipped silently, with no error.
  `*UnitTest` and `*IntegrationTest` always match.
- Ensure the test is under `src/test/java`

### Debug Commands

```bash
# Run with full stack traces
mvn test -X

# Run specific test with debug output
mvn test -Dtest=YourTest -Dmaven.surefire.debug

# Check test compilation
mvn test-compile
```

## Adding a Test

1. Put it under `src/test/java`, in the package mirroring the code under test
2. Extend the right base class — `CarlosTestBase` for Spring + H2 integration tests,
   `CarlosUnitTestBase` for mocked unit tests, or a domain base such as
   `DemographicUnitTestBase`
3. Name it `*UnitTest` or `*IntegrationTest` so surefire picks it up
4. Use AssertJ assertions and `@DisplayName`
5. Tag it (`@Tag("unit")`, `@Tag("dao")`, ...) so `-Dgroups=` filtering works

## Resources

### Documentation
- [`modern-test-framework-guide.md`](modern-test-framework-guide.md) - This guide
- [`test-writing-guide.md`](test-writing-guide.md) - Patterns and static mocking
- [`modern-test-framework-complete.md`](modern-test-framework-complete.md) - Deep reference
- `CLAUDE.md` - Project context including the test section

### Examples
- `io.github.carlos_emr.carlos.tickler.dao.*` - DAO integration tests
- `io.github.carlos_emr.carlos.tickler.manager.*` - Service unit tests
- `io.github.carlos_emr.carlos.test.base.*` - Framework base classes

### Tools
- JUnit (Jupiter programming model; still the reference for JUnit 6): https://junit.org/junit5/docs/current/user-guide/
- AssertJ: https://assertj.github.io/doc/
- Mockito: https://javadoc.io/doc/org.mockito/mockito-core/latest/
