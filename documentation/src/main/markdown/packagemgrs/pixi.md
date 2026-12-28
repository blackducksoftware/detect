# Pixi support

## Related properties

[Detector properties](../properties/detectors/pixi.md)

## Overview

[detect_product_short] includes one Pixi detector:

* Pixi CLI Detector

## Pixi CLI Detector

* Detector for [Pixi](https://pixi.prefix.dev/latest/) workspaces, extracts **direct and transitive dependencies** of Conda and PyPI packages using the [pixi list](https://pixi.prefix.dev/latest/reference/cli/pixi/list/) and [pixi tree](https://pixi.prefix.dev/latest/reference/cli/pixi/tree/) commands.

**Requirements:**
* A `pixi.toml` file, or a `pyproject.toml` file containing a `[tool.pixi.workspace]` (or legacy `[tool.pixi.project]`) section, must be present in the project.
* A `pixi.lock` file must be present in the same directory as the manifest. If it is missing, run `pixi lock` and then run [detect_product_short] again.
* A `pixi` executable, version 0.85.0 or later, must be available on the system. To specify a custom Pixi executable path, use the `detect.pixi.path` property.

**Behavior:**
* Executes `pixi info` to find the workspace's environments and the platforms each environment targets.
* Executes `pixi list` and `pixi tree` for each environment and platform, and parses the output to construct a hierarchical **dependency graph**.
* Reads dependency information from `pixi.lock` only. The commands run with `--locked` and `--no-install`, so the detector does not install packages, create a `.pixi` directory, or modify `pixi.lock`.
* Reports Conda packages with the Anaconda forge, including the build and the platform of each package, and PyPI packages with the PyPI forge.
* Creates one code location per environment, with the dependencies of all its platforms merged.

<note type="note">If `pixi.lock` is out of date with the manifest, the scan fails. Run `pixi lock` to update it and then run [detect_product_short] again.</note>

## Environment and Platform Selection

By default, the Pixi CLI Detector scans every environment of the workspace for every platform the environment targets. These properties limit the scan:

**Configuration Options:**
* `detect.pixi.environment` - A comma-separated list of environments to scan (e.g., `default,test`).
* `detect.pixi.platform` - A comma-separated list of platforms to scan (e.g., `linux-64,win-64`). An environment is scanned only for the listed platforms it targets, and environments that target none of them are skipped.

If an environment or platform does not exist in the workspace, the scan fails and the log lists the valid names. The two properties can be combined.

## Interaction with Other Detectors

* When the Pixi CLI Detector applies to a directory, the Conda, PIP, Poetry, Setuptools, and UV detectors in the same directory yield to it. They yield even when the `pixi` executable is not available, in which case the Pixi CLI Detector fails. Install `pixi`, or set `--detect.excluded.detectors="Pixi CLI"` to run those detectors instead.
* The `.pixi` directory, which holds environments installed by Pixi, is excluded by default from detector search.
