package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.io.File;
import java.io.IOException;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tomlj.TomlParseResult;

import com.blackduck.integration.common.util.finder.FileFinder;
import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.ExecutableUtils;
import com.blackduck.integration.detectable.detectable.DetectableAccuracyType;
import com.blackduck.integration.detectable.detectable.Requirements;
import com.blackduck.integration.detectable.detectable.annotation.DetectableInfo;
import com.blackduck.integration.detectable.detectable.exception.DetectableException;
import com.blackduck.integration.detectable.detectable.executable.DetectableExecutableRunner;
import com.blackduck.integration.detectable.detectable.executable.resolver.PixiResolver;
import com.blackduck.integration.detectable.detectable.result.DetectableResult;
import com.blackduck.integration.detectable.detectable.result.FileNotFoundDetectableResult;
import com.blackduck.integration.detectable.detectable.result.FilesNotFoundDetectableResult;
import com.blackduck.integration.detectable.detectable.result.PixiExecutableVersionMismatchResult;
import com.blackduck.integration.detectable.detectable.result.SectionNotFoundDetectableResult;
import com.blackduck.integration.detectable.detectable.util.SemVerComparator;
import com.blackduck.integration.detectable.detectable.util.TomlFileUtils;
import com.blackduck.integration.detectable.detectables.pixi.PixiVersionUtils;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.extraction.ExtractionEnvironment;
import com.blackduck.integration.executable.ExecutableOutput;

@DetectableInfo(
    name = "Pixi CLI",
    language = "Python",
    forge = "Anaconda, PyPI",
    accuracy = DetectableAccuracyType.HIGH,
    requirementsMarkdown = "Files: pixi.toml, or pyproject.toml containing a [tool.pixi.workspace] (or legacy [tool.pixi.project]) section, and pixi.lock. Executable: pixi " + PixiCliDetectable.MINIMUM_PIXI_VERSION + " or later."
)
public class PixiCliDetectable extends Detectable {
    public static final String MINIMUM_PIXI_VERSION = "0.85.0";

    private static final String PIXI_TOML = "pixi.toml";
    private static final String PYPROJECT_TOML = "pyproject.toml";
    private static final String PIXI_LOCK = "pixi.lock";
    // Pixi requires one of these tables in a pyproject.toml; [tool.pixi.project] is the legacy name of [tool.pixi.workspace].
    private static final String TOOL_PIXI_WORKSPACE_KEY = "tool.pixi.workspace";
    private static final String TOOL_PIXI_PROJECT_KEY = "tool.pixi.project";

    private final Logger logger = LoggerFactory.getLogger(this.getClass());
    private final FileFinder fileFinder;
    private final PixiResolver pixiResolver;
    private final DetectableExecutableRunner executableRunner;
    private final PixiCliExtractor pixiCliExtractor;
    private final PixiCliOptions pixiCliOptions;

    private ExecutableTarget pixiExe;

    public PixiCliDetectable(
        DetectableEnvironment environment,
        FileFinder fileFinder,
        PixiResolver pixiResolver,
        DetectableExecutableRunner executableRunner,
        PixiCliExtractor pixiCliExtractor,
        PixiCliOptions pixiCliOptions
    ) {
        super(environment);
        this.fileFinder = fileFinder;
        this.pixiResolver = pixiResolver;
        this.executableRunner = executableRunner;
        this.pixiCliExtractor = pixiCliExtractor;
        this.pixiCliOptions = pixiCliOptions;
    }

    @Override
    public DetectableResult applicable() {
        Requirements requirements = new Requirements(fileFinder, environment);

        File pixiToml = fileFinder.findFile(environment.getDirectory(), PIXI_TOML);
        if (pixiToml != null) {
            requirements.explainFile(pixiToml);
        } else {
            File pyprojectToml = fileFinder.findFile(environment.getDirectory(), PYPROJECT_TOML);
            if (pyprojectToml == null) {
                return new FilesNotFoundDetectableResult(PIXI_TOML, PYPROJECT_TOML);
            }
            if (!hasPixiSection(pyprojectToml)) {
                return new SectionNotFoundDetectableResult(PYPROJECT_TOML, TOOL_PIXI_WORKSPACE_KEY + " or " + TOOL_PIXI_PROJECT_KEY);
            }
            requirements.explainFile(pyprojectToml);
        }

        // 'pixi list' and 'pixi tree' read the lock file and, being run with --locked, never create or update it.
        requirements.file(PIXI_LOCK, () -> {
            logger.debug(
                "Found a Pixi manifest in {} but no {}. Pixi CLI detector is not applicable; run 'pixi lock' to generate it.",
                environment.getDirectory().getAbsolutePath(),
                PIXI_LOCK
            );
            return new FileNotFoundDetectableResult(PIXI_LOCK);
        });
        requirements.ifCurrentlyMet(() -> logger.debug("Found {} in {}.", PIXI_LOCK, environment.getDirectory().getAbsolutePath()));
        return requirements.result();
    }

    @Override
    public DetectableResult extractable() throws DetectableException {
        Requirements requirements = new Requirements(fileFinder, environment);
        pixiExe = requirements.executable(pixiResolver::resolvePixi, "pixi");
        if (pixiExe == null) {
            return requirements.result();
        }

        Optional<String> pixiVersion = detectPixiVersion(pixiExe);
        if (pixiVersion.isEmpty() || new SemVerComparator().compare(pixiVersion.get(), MINIMUM_PIXI_VERSION) < 0) {
            return new PixiExecutableVersionMismatchResult(MINIMUM_PIXI_VERSION, pixiVersion.orElse(null));
        }
        logger.debug("Using pixi version {}.", pixiVersion.get());

        return requirements.result();
    }

    @Override
    public Extraction extract(ExtractionEnvironment extractionEnvironment) {
        return pixiCliExtractor.extract(environment.getDirectory(), pixiExe, pixiCliOptions);
    }

    private boolean hasPixiSection(File pyprojectToml) {
        try {
            TomlParseResult parseResult = TomlFileUtils.parseFile(pyprojectToml);
            return parseResult.isTable(TOOL_PIXI_WORKSPACE_KEY) || parseResult.isTable(TOOL_PIXI_PROJECT_KEY);
        } catch (IOException e) {
            logger.warn("Unable to read {}: {}", pyprojectToml.getAbsolutePath(), e.getMessage());
            return false;
        }
    }

    private Optional<String> detectPixiVersion(ExecutableTarget pixiExecutable) {
        try {
            ExecutableOutput versionOutput = executableRunner.executeSuccessfully(
                ExecutableUtils.createFromTarget(environment.getDirectory(), pixiExecutable, "--version")
            );
            return PixiVersionUtils.parseVersion(versionOutput.getStandardOutput());
        } catch (Exception e) {
            logger.debug("Unable to run 'pixi --version'.", e);
            return Optional.empty();
        }
    }
}
