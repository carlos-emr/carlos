# Excelleris Lab Pull

The Python downloader and uploader is maintained in
[**carlos-emr/carlos-labpull**](https://github.com/carlos-emr/carlos-labpull).
See the [setup and operations guide](https://github.com/carlos-emr/carlos-labpull/blob/main/docs/excelleris-pull.md)
for CARLOS and OSCAR 19 configuration, package installation, and scheduler migration.

For a manual Python installation, use the same service account, configuration,
and queue when switching commands. Disable the old cron entry or timer and let
any active run finish before enabling the new schedule. The [previous manual-install guide](https://github.com/carlos-emr/carlos/blob/8398ce65a7015d00632a16caa3c3d12ba86e5c41/docs/excelleris-pull.md)
remains available for rollback.

The shell and Mule deployment uses [ExcellerisDownload.sh](../release/ExcellerisDownload.sh).
