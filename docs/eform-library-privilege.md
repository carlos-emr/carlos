# CARLOS EMR eForm library privilege

## 1. The rule

`EFormLibraryAccess` requires `_admin.eform` write or `_admin` write for library management. Use `_eform` read to list, open, preview and export templates or display shared assets. Use `_eform` write to fill and save patient forms.

## 2. Why

eForm templates and shared scripts run on the application origin with the privileges of the person who opens a form. Keep template and shared-asset authorship within the administrative trust boundary. [AUTH-HIGH-04](https://github.com/carlos-emr/carlos/issues/6515)

## 3. Equivalent privileges

`_admin.eform` write is security-equivalent to `_admin`. Grant it only to people you would make full administrators. This holds until eForm rendering is isolated onto a separate or sandboxed origin.

## 4. Endpoints

| Surface | Routes | Required access |
| --- | --- | --- |
| Struts library template changes | `eform/editForm`, `eform/uploadHtml`, `eform/manageEForm?method=importEForm`, `eform/restoreEForm`, `eform/delEForm` | Library write |
| Struts shared-asset changes | `eform/imageUpload`, `eform/deleteImage` | Library write |
| Struts group changes | `eform/addGroup`, `eform/addToGroup`, `eforms/removeFromGroup`, `eforms/delGroup` | Library write |
| Management pages | `eform/efmformmanager`, `eform/efmformmanagerdeleted`, `eform/efmformmanageredit`, `eform/efmimagemanager`, `eform/efmmanageformgroups`, `eform/Eform_dbtags` | Library write |
| Upload and import pages | `eform/partials/upload`, `eform/partials/import`, `eform/partials/upload_image` | Library write |
| Editors | `eform/eformGenerator`, `eform/visualEformEditor` | Library write, plus `_eform` read to pre-load an existing template in the visual editor |
| REST writes | `POST /ws/rs/eform/`, `POST /ws/rs/eform/json`, `PUT /ws/rs/eform/{id}`, `PUT /ws/rs/eform/{id}/json` | Library write |
| Template reads | `eform/manageEForm?method=exportEForm`, `eform/displayImage`, `GET /ws/rs/eform/{id}`, and form preview | `_eform` read |
| Clinical work | `eform/efmformslistadd`, `eform/efmmanageindependent`, `eform/efmmanageindependentdeleted`, and patient form saves | `_eform` write |

The seeded `admin` role has no `_eform` row. Library writers can use the HTML source editor and need a separate `_eform` read grant to preview, export, or pre-load a template in the visual editor. An account with only `_admin.eform` write can reach Forms/eForms through the legacy Administration page at `/admin/ViewAdmin`.

## 5. Browser policies

New and saved patient forms use the same policy. Existing eForms rely on inline scripts and styles. The library write privilege controls who can author those scripts, and the policy restricts where the browser can load resources.

```text
default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; frame-src 'self' blob:; base-uri 'none'; frame-ancestors 'self'
```

Letter templates and the letter editor's help document served from the clinic disk use this policy.

```text
default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; base-uri 'none'; form-action 'none'; frame-ancestors 'self'
```

| Policy | Document scripts | Parent can edit | Print |
| --- | --- | --- | --- |
| No policy | Allowed | Yes | Yes |
| `sandbox` | Blocked | No | No |
| `sandbox allow-same-origin` | Blocked | Yes | No |
| `sandbox allow-same-origin allow-modals` | Blocked | Yes | Yes |
| Clinic-disk policy | Blocked | Yes | Yes |

The letter editor remains same-origin so its parent can edit and print the frame. Streaming the document bytes bypasses the CSRF script injector. The request skip attribute suppresses the logout script injector. Both scripts remain available in the parent page. Only immutable WAR copies use their original serving path. Chromium is the browser covered by the letter regression checks. A previously seeded template can still contain an inline `onLoad` handler. Chromium can log a refusal when opening it, and the parent editor enables editing independently.

## 6. Upgrading

On a multi-node installation, stop or drain every old application node before reopening traffic on the upgraded nodes. Old nodes still authorize library changes using the clinical write grant, so this change requires a coordinated cutover.

Review existing grants. A person who previously maintained templates through a clinical role now needs library write access. Grant `_eform` read separately where preview and export are needed.

```sql
SELECT roleUserGroup, objectName, privilege
FROM secObjPrivilege
WHERE objectName IN ('_admin', '_admin.eform', '_eform')
ORDER BY objectName, roleUserGroup;
```

Audit templates and shared assets written before the upgrade. Compare unexpected authors, timestamps and file contents with a trusted backup, and review `secUserRole` for unexpected administrator grants.

```sql
SELECT fid, form_name, form_creator, form_date, form_time, status
FROM eform
ORDER BY form_date DESC, form_time DESC;
```

Run this from the eForm image directory.

```sh
find . -maxdepth 1 -type f \( -iname '*.js' -o -iname '*.mjs' -o -iname '*.html' -o -iname '*.htm' -o -iname '*.rtl' -o -iname '*.svg' -o -iname '*.css' \) -printf '%TY-%Tm-%Td %TH:%TM  %f\n' | sort
```

## 7. Adding a library endpoint

Use `EFormLibraryAccess.requireWrite` in Struts and `EFormLibraryAccess.canWrite` in REST. Add coverage to the library authorization unit and browser checks.
