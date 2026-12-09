---
description: "Struts 2Action security and structure patterns"
applyTo: "**/*2Action.java"
---

# Struts2 2Action Rules

## MANDATORY Security Check (FIRST operation in every method)

```java
LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
if (!securityInfoManager.hasPrivilege(loggedInInfo, "_objectname", "r" /* or "w"/"d" per operation */, null)) {
    throw new SecurityException("missing required sec object (_objectname)");
}
```

**POST-only mutator exception**: Unconditional mutator actions (or mutating dispatches after any required read gate) may reject non-`POST` requests with `HTTP 405` (`Allow: POST`, returning `NONE`) immediately before `SecurityInfoManager.hasPrivilege(...)` so unsafe `GET`/`HEAD` requests neither execute side effects nor act as privilege probes (aligned with `HttpMethodGuardFilter` and `MutatorActionGetRejectionContractUnitTest`).

## Required Imports

```java
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.ActionSupport;
```

Do NOT use legacy `com.opensymphony.xwork2.*` imports.

## Spring Integration

Use `SpringUtils.getBean()` for dependency injection:
```java
private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
```

## Package Namespace

Use `io.github.carlos_emr.carlos.*` for all new code. NOT `org.oscarehr.*`.

## Struts Configuration

Add new action mappings to the appropriate domain-specific `struts-*.xml` file (not `struts.xml`).
