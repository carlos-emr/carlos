# PR #6437 review: Rourke Baby Record 2014 eForm browser check

Synthetic harness (no patient data) used to review PR #6437. It serves the same stored-form
script tags two ways, with CARLOS's eForm head scripts (jQuery 3.7.1, jQuery UI, are-you-sure)
loaded first, as `efmshowform_data.jsp` does:

- **Before (`main`)**: the form's own `../js/jquery-1.9.1.min.js` and
  `../share/javascript/prototype.js`, which CARLOS no longer ships (404).
- **After (PR head 10972a8)**: the tags `EForm.setContextPath("/carlos")` emits on the PR branch,
  served from the PR's `src/main/webapp` (the `jquery-1.12.0.min.js` bundle is jQuery 3.7.1 +
  `jquery-compat.js`, as `EFormAssetDeployer` builds it).

`rbr-sim.js` reproduces the script patterns the PR describes for `rbr2014.js`; it is not the
real form, which is not in this repository.

Reproduce: export `src/main/webapp/{library/jquery,js/jquery.are-you-sure.js,share/javascript/prototype-compat.js}`
from each ref into `web-main/` and `web-pr/`, then `node server.js & node shoot.js out.png`.
