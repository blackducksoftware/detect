package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.io.File;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.blackduck.integration.bdio.graph.BasicDependencyGraph;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectable.codelocation.CodeLocation;
import com.blackduck.integration.detectable.extraction.Extraction;

/**
 * Placeholder. Extraction (pixi info / list / tree) is added in a follow-up change; for now this only proves that the
 * detectable gets through the applicable and extractable phases.
 */
public class PixiCliExtractor {
    private final Logger logger = LoggerFactory.getLogger(this.getClass());

    public Extraction extract(File sourceDirectory, ExecutableTarget pixiExe) {
        logger.warn("Pixi extraction is not implemented yet; reporting an empty code location for {}.", sourceDirectory);
        return new Extraction.Builder().success(new CodeLocation(new BasicDependencyGraph())).build();
    }
}
