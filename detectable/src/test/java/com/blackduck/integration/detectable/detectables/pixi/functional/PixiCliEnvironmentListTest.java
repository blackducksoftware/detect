package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import org.jetbrains.annotations.NotNull;

import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;

/** detect.pixi.environment=default,test: both environments, one code location each. */
public class PixiCliEnvironmentListTest extends DetectableFunctionalTest {
    public PixiCliEnvironmentListTest() throws IOException {
        super("pixi-environment-list");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, ALL_ENVIRONMENTS, ALL_PLATFORMS);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Arrays.asList(DEFAULT, TEST), Collections.emptyList());
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, PIXI_RESOLVER, options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        assertAllEnvironmentsAllPlatforms(extraction);
    }
}
