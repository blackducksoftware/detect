package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
import java.util.Collections;

import org.jetbrains.annotations.NotNull;

import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;
import com.blackduck.integration.detectable.util.graph.GraphAssert;

/** detect.pixi.environment=default, detect.pixi.platform=win-64: that pair only. */
public class PixiCliSingleEnvironmentAndPlatformTest extends DetectableFunctionalTest {
    public PixiCliSingleEnvironmentAndPlatformTest() throws IOException {
        super("pixi-environment-platform");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatform(this, DEFAULT, WIN_64);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Collections.singletonList(DEFAULT), Collections.singletonList(WIN_64));
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, PIXI_RESOLVER, options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        GraphAssert graphAssert = assertSingleCodeLocation(extraction);
        graphAssert.hasRootSize(2);
        graphAssert.hasRootDependency(numpy(WIN_64));
        graphAssert.hasRootDependency(REQUESTS);
        graphAssert.hasNoDependency(PYTEST);
        graphAssert.hasNoDependency(RICH);
    }
}
