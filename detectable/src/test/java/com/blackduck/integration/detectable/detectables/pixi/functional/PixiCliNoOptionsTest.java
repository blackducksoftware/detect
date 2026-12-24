package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;

import org.jetbrains.annotations.NotNull;

import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;

/** No detect.pixi.environment or detect.pixi.platform: all 6 pairs, one code location per environment. */
public class PixiCliNoOptionsTest extends DetectableFunctionalTest {
    public PixiCliNoOptionsTest() throws IOException {
        super("pixi-all");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, ALL_ENVIRONMENTS, ALL_PLATFORMS);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, PIXI_RESOLVER, PixiCliOptions.scanEverything());
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        assertAllEnvironmentsAllPlatforms(extraction);
    }
}
