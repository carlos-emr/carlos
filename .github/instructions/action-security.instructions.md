---
description: "Page controller security and structure patterns"
applyTo: "**/*Controller.java,**/Login2Action.java"
---

# Page Controller Rules

Guide with a complete example: `docs/web-pages.md`.

## MANDATORY: every handler declares who may use it

Exactly one mark on the handler, or on its class for all handlers without a mark of their own:

```java
@RequiresPrivilege("_objectname")                                              // a user with the right to read
@RequiresPrivilege(value = "_objectname", level = SecurityInfoManager.WRITE)   // or UPDATE, DELETE, per operation
@RequiresSignIn("why that is enough, or which right the handler checks")       // every signed-in user
@PublicPage                                                                    // everybody; also on the list of LoginFilter
```

## MANDATORY: checks that a declaration cannot make (FIRST operation in the handler)

A right for ONE patient, a right that depends on the request, and a second right that is needed as well:

```java
if (!securityInfoManager.hasPrivilege(loggedInInfo, "_objectname", "r" /* or "w"/"u"/"d" per operation */, demographicNo)) {
    throw new SecurityException("missing required sec object (_objectname)");
}
```

Such a handler has `@RequiresSignIn("checks _objectname for the patient")`. Do not declare `@RequiresPrivilege` for a right that is only checked for a patient: it would refuse a user who has the right for this patient alone.

## Writes answer POST only

`@PostMapping` for everything that changes something. The servlet answers any other method with `HTTP 405` and `Allow: POST` before it looks at the right, so an unsafe `GET`/`HEAD` neither executes side effects nor acts as a privilege probe.

Where an address has to keep a parameter that chooses the write, the handler refuses `GET`/`HEAD` itself before any side effect, and the class is registered in `MutatorActionGetRejectionContractUnitTest` (aligned with `HttpMethodGuardFilter`).

## Structure

- One object serves all requests: collaborators come through the only constructor into `final` fields. No field for anything that belongs to a request, no `SpringUtils.getBean()`, no `@Autowired` field.
- Each operation has its own address without extension, written whole on its handler. No parameter such as `method` or `action` chooses an operation.
- Input comes as `@RequestParam` or as a class `XxxForm` with exactly the fields of the form. Never an entity.
- The answer is the name of a page, `redirect:/...`, `forward:/...`, or `null` if the handler has written the answer. Never build it from a value of the request.
- After a change of an address, an HTTP method or a handler, update the route table: `mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true`.

## Package Namespace

Use `io.github.carlos_emr.carlos.*` for all new code. NOT `org.oscarehr.*`.
