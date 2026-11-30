# Midas 1.1 release checklist

Candidate: 1.1.0-rc.1. The published v1.0.0 remains unchanged.

Before tagging a stable release:
- Verify the candidate application CI, including Java integration tests, browser checks, packaged application smoke checks, Docker deployment and recovery drills.
- Verify both relay-research order blocks and their evidence manifests against the same candidate commit.
- Review the candidate executable and verification artifacts. Record the actual workflow URLs and measured results; do not copy old numbers as new ones.
- Confirm local XML compatibility and consent/privacy regression checks.
- Review README, security limits and changelog; distinguish experimental CDC from the default polling deployment.
- Publish a stable release only after these checks and any necessary fixes. Do not claim regulatory certification or official ISO 20022/FAPI support.

Release candidate JAR is retained by successful application CI. The research workflow retains raw results separately for each order. No automatic stable release publication is configured for this candidate.

## Stable release gate

The 1.1.0 versioned build is now prepared. The release workflow is triggered by either application or research workflow completion. It requires successful push runs for the same main-branch commit, both research artifact manifests and the exact tested executable. It validates the recorded artifact hashes and measured sample counts, publishes the executable and raw research JSON bundle with checksums, and records the source workflow URLs. The stable tag is not created if either verification fails or the commit is no longer main. v1.0.0 remains available until publication.
