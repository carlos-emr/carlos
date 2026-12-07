# Delegated administration boundaries

CARLOS EMR lets a clinic delegate user administration without handing out full administrative
authority. This page explains the server-side rules (issue #6860) and the one step a multisite
installation needs so that some account keeps unrestricted authority.

## Who is which kind of administrator

`UserAdminTargetValidator` (`admin/service`) is the single authority for these decisions.

| Caller | Held privileges | Reach |
|---|---|---|
| **Unrestricted administrator** (super-administrator) | `_admin` write, and **not** site-scoped | Every account, role, site and `secObjPrivilege` row, as before #6860. |
| **Delegated user administrator** | `_admin.userAdmin` write without `_admin` write | Accounts and roles that grant neither `_admin` nor `_all`. |
| **Site-scoped administrator** | `multisites=on` and `_site_access_privacy` read | Only providers sharing an *active* site with the caller, only the caller's own active sites, never the configured super-root role (`multioffice.admin.role.name`), and never accounts holding `_admin`/`_all`. This applies even when the caller also holds `_admin` write. |

Every administrator who is not unrestricted is held to these ceilings:

- They cannot view, edit, delete, reset MFA on, or change roles of an account that holds `_admin` or
  `_all`, whether through the `admin` role, a custom role, or a provider-keyed grant.
- They cannot assign `admin`, the super-root role, or any role granting `_admin` or `_all`. They can
  replace or remove an existing assignment only when they could assign its role.
- They cannot rebind a login to another provider (`Security.provider_no`).
- Only an unrestricted administrator can change `secObjPrivilege` rows (Provider Privilege).

The site-access lookup fails closed: if the `_site_access_privacy` check errors, the operation fails.
It is never treated as unrestricted.

## Multisite installations: keep one unrestricted administrator

The seed data grants the `admin` role `_site_access_privacy` (`x`), and the shipped
`carlos.properties` names `admin` as the super-root role (`multioffice.admin.role.name=admin`). With
`multisites=on`, every `admin` holder is therefore site-scoped. Without the step below, no account
is unrestricted. Nobody could then assign `admin`, administer an admin account, or edit
`secObjPrivilege` rows from the UI.

Before enabling `multisites`, or right after upgrading a multisite installation:

1. Create a dedicated role, for example `superadmin`, that grants `_admin` (`x`) and the other
   objects the administrators need. Do **not** grant it `_site_access_privacy`.
2. Assign that role to the designated unrestricted administrators. Do **not** also assign them
   `admin`, because the `admin` role's `_site_access_privacy` grant would make them site-scoped again.
3. Set `multioffice.admin.role.name=superadmin` so site-scoped administrators can neither target nor
   assign it.

Single-site installations (`multisites` off, the default) need no change: any `_admin` write holder
stays unrestricted.

## Related checks

- Unit and integration tests: `UserAdminTargetValidatorUnitTest`,
  `UserAdminTargetValidatorIntegrationTest`, `ProviderPrivilegeServiceUnitTest`,
  `ProviderRoleUpdateServiceUnitTest`, `AdminPrivilegeBoundaryAndMultisiteUnitTest`.
- `scripts/delegated-admin-installed-playwright-checks.js` runs against an installed deployment. It
  signs in as a delegated administrator and proves the refusals, with nothing written.
- `scripts/delegated-admin-boundaries-playwright-checks.js` is a standalone source-contract check.
- `scripts/admin-role-management-playwright-checks.js` checks the role-rights page (ProviderPrivilege)
  for each grant. A delegated `_admin.userAdmin` write holder sees the list only: no Add form and no row
  Update or Delete.
- Two installed checks need the `caisi-admin` profile:
  - `scripts/admin-issue-editor-save-playwright-checks.js`: issue Edit saves the existing row in place.
  - `scripts/admin-facility-messages-playwright-checks.js`: an all-facilities message saves in place, and a
    malformed expiry is answered 400.
