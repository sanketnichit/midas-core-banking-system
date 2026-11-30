# Midas 1.1 release verification

Published [v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) on 30 November 2026 from commit `9211a98422eafdf12cbb68d1bde3e28acd70488e`.

- [x] Application CI, 83 Java tests, browser, smoke, Docker and recovery checks: [run](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978328).
- [x] Both relay order blocks and evidence manifests: [run](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978279).
- [x] Release gate validated same-commit artifacts and published the binary, research ZIP and checksums.
- [x] Consent/privacy and local XML regression tests passed in the released build.
- [x] Release documentation updated with actual measured outcomes and limitations.

The release gate does not overwrite the existing tag. The earlier v1.0.0 release remains available. See [verified results](research/release-1.1-results.md).
