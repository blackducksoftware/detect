# Current [detect_product_short] release notes

**Notices**

* Please make use of repo.blackduck.com and detect.blackduck.com for code downloads.
	* [detect_product_short] script downloads should only be accessed via detect.blackduck.com.
	* [detect_product_short] 10.0.0 and later will only work when using repo.blackduck.com.

* [bd_product_long] [SCA Scan Service (SCASS)](https://community.blackduck.com/s/question/0D5Uh00000O2ZSYKA3/black-duck-sca-new-ip-address-requirements-for-2025) requires customers add or update IP addresses configured in their network firewalls or allow lists. This action is required to successfully route scan data to the service for processing.

	* scass.blackduck.com - 35.244.200.22
	* na.scass.blackduck.com - 35.244.200.22
	* na.store.scass.blackduck.com - 34.54.95.139
	* eu.store.scass.blackduck.com - 34.54.213.11
	* eu.scass.blackduck.com - 34.54.38.252

* **Removal of Java 8 support** - Support for Java 8 has been removed in compliance with EU Cyber Resilience Act (CRA) requirements.
* **Deprecation of support for Java versions earlier than 17** - Support for Java versions earlier than 17 has been deprecated in [detect_product_short] 12.0.0 and will be removed in 13.0.0 to align with EU Cyber Resilience Act (CRA) requirements and compliance timelines.
* **Deprecation of Docker Inspector** - Docker Inspector has been deprecated and will be removed in 13.0.0 release.

## Version 12.4.0

### New features

* Added the Pixi CLI Detector, which extracts direct and transitive Conda and PyPI dependencies from `pixi.lock` using the `pixi list` and `pixi tree` commands. The detector runs when `pixi.lock` and either `pixi.toml` or a `pyproject.toml` with a `[tool.pixi.workspace]` section are present in the project, and requires `pixi` 0.85.0 or later. For more information, see [Pixi support](packagemgrs/pixi.md). When the Pixi CLI Detector applies, the Pip, Setuptools, Conda, Poetry and UV detectors do not run in the same directory, even if `pixi` is not installed.

## Version 12.3.0

### New features

*  

### Resolved issues

* (IDETECT-5364) Fixed a Bazel scan failure (exit code 7) that affected BZLMOD projects. [detect_product_short] now correctly skips the legacy `maven_jar` pipeline in BZLMOD mode, which does not support it.
* (IDETECT-5391) Fixed a Java Virtual Machine (JVM) warning about final field mutation (JEP 500) that appeared in the console output when [detect_product_short] ran on Java 26 or later. The warning did not affect scan results.
* (IDETECT-5404) Fixed an issue where the NPM Package Lock detector did not exclude `devOptional` packages when `detect.npm.dependency.types.excluded` was set to `DEV,OPTIONAL`.

### Dependency Updates

* Updated Guava to version 33.8.0.
* Updated Jackson libraries to version 2.23.1.
* Updated Apache Tika library to version 3.4.0.
