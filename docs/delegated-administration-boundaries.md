# Delegated administration boundaries

CARLOS EMR lets a clinic delegate user administration without handing out full administrative
authority. This page explains the server-side rules (issue #6860) and how a multisite installation
keeps an unrestricted administrator.

## Who is which kind of administrator

`UserAdminTargetValidator` (`admin/service`) is the single authority for these decisions.

| Caller | Held privileges | Reach |
|---|---|---|
| **Unrestricted administrator** (super-administrator) | `_admin` write, and **not** site-scoped | Every account, role, site and `secObjPrivilege` row, as before #6860. |
| **Delegated user administrator** | `_admin.userAdmin` write without `_admin` write | Other accounts, and roles that grant neither `_admin` nor `_all` and no protected right the caller lacks (see below). |
| **Site-scoped administrator** | `multisites=on` and `_site_access_privacy` read | Only providers sharing an *active* site with the caller, only the caller's own active sites, never the configured super-root role (`multioffice.admin.role.name`), and never accounts holding `_admin`/`_all`. This applies even when the caller also holds `_admin` write, unless the caller also holds the super-root role (see below). |

Every administrator who is not unrestricted is held to these ceilings:

- They cannot view, edit, delete, reset MFA on, or change roles of an account that holds `_admin` or
  `_all`, whether through the `admin` role, a custom role, or a provider-keyed grant.
- They cannot assign `admin`, the super-root role, or any role granting `_admin` or `_all`. They can
  replace or remove an existing assignment only when they could assign its role.
- They cannot administer their own account: it is not listed, and changing its roles, login, MFA or
  provider record is refused. This stops a delegated administrator from granting themselves a role or
  removing one that restricts them.
- They cannot rebind a login to another provider (`Security.provider_no`).
- Only an unrestricted administrator can change `secObjPrivilege` rows (Provider Privilege).

A delegated user administrator (without `_admin` write) is held to one more ceiling, the same one
the Provider Privilege editor applies:

- They can assign or remove a role only when they hold every right it grants on protected objects:
  `_admin.*`, `_site_access_privacy` and `_team_access_privacy`. Deny (`o`) rows do not count, because
  they only narrow the holder's access.
- No role granting `_admin.userAdmin` can be assigned or removed by them. Only an unrestricted
  administrator delegates user administration.

Example: the seed `doctor` role grants `_admin.document` (`x`) and `_admin.flowsheet` (`r`). A
delegated administrator can assign `doctor` only while holding both rights, for example by holding
`doctor` themselves. A role granting `_admin.reporting` cannot be handed out by a delegated
administrator who lacks `_admin.reporting`. A site-scoped administrator who holds `_admin` write is
not limited by this ceiling.

The site-access lookup fails closed: if the `_site_access_privacy` check errors, the operation fails.
It is never treated as unrestricted.

## Provider numbers and role names

The provider editor accepts new numbers from `1` through `999999`, without leading zeros.
Automatic numbering checks the generated number. An edit can keep an existing identifier
of one to six ASCII letters or digits, including leading zeros, only on the exact stored record.
Both operations refuse numbers matching a configured role or security object.

The privilege table uses one column for roles and individual providers. If a legacy provider
number matches a configured role after trimming and ignoring ASCII case, the role owns the
group. Only an active assignment grants its rights, at ordinary role priority. This also
applies to restrictions, including patient-specific rows. **Before upgrading**, review any
same-named groups and reconcile individual grants and restrictions with the intended roles.
The change does not rename existing accounts or rewrite privilege rows.

## Concurrent changes

Role assignments (`ProviderRoleUpdateService`), role rights (`ProviderPrivilegeService`), login creation,
edits and removal, and MFA resets each run in one transaction that first takes the shared administration
lock (`SecRoleDao.lockRoleAdministration`). The role and login paths then recheck the acting
administrator's own `_admin` / `_admin.userAdmin` write authority
(`UserAdminTargetValidator.lockForStaffAdministration`) and the target under that lock, so a
change to the administrator's roles committed a moment earlier is seen before anything is written.
Role assignments also lock the target provider and assignment rows, and refuse a form whose
previous role no longer matches the stored one. The Provider Role page makes each change through
`UserAdminTargetValidator.changeStaffRole`, so the role row, its recycle-bin copy and the OSCAR
program membership are written in that one transaction or not at all.

## Multisite installations: the super-root role is the unrestricted administrator

`multioffice.admin.role.name` names the super-root role, "the real admin role" (`admin` in the
shipped `carlos.properties`). With `multisites=on`, an account that holds `_admin` write **and** an
active assignment of that role is an unrestricted administrator, even when one of its roles grants
`_site_access_privacy`. The seed data grants the `admin` role `_site_access_privacy` (`x`), so
without this rule no account would be unrestricted on a multisite installation, and nobody could
assign `admin`, administer an admin account, or edit `secObjPrivilege` rows from the UI. The same
rule lets that administrator generate clinic-wide ("All Providers") BC Teleplan batches and open the
batches made before the upgrade, which record no practitioners (`BcTeleplanAccessValidator`). The
rule is `SuperRootRole.isHeldByFullAdministrator`. It does not change which sites, providers and
appointments the account sees in schedules and billing pickers.

To give a site its own administrators, create a separate role (for example `siteadmin`) that grants
`_admin` (or only `_admin.userAdmin`) and `_site_access_privacy` (`r` or `x`), and assign that
role instead of the super-root role. Its holders are site-scoped: they reach only providers who
share an active site with them, and they can neither assign the super-root role nor administer the
accounts that hold it. Do not give site administrators the super-root role.

If `multioffice.admin.role.name` is blank, or names a role no administrator holds, every `_admin`
holder who also holds `_site_access_privacy` is site-scoped, and the UI cannot undo that, because
only an unrestricted administrator may change `_admin` grants. To recover, set
`multioffice.admin.role.name` to a role an administrator holds, or turn `multisites` off, make the
change, and turn it back on. Both property changes take effect after a restart.

Single-site installations (`multisites` off, the default) need no change: any `_admin` write holder
stays unrestricted.

## Related checks

- Unit and integration tests: `UserAdminTargetValidatorUnitTest`,
  `UserAdminTargetValidatorIntegrationTest`, `ProviderPrivilegeServiceUnitTest`,
  `ProviderRoleUpdateServiceUnitTest`, `AdminPrivilegeBoundaryAndMultisiteUnitTest`,
  `ClinicRoleAdministrationConcurrencyIntegrationTest`.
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
