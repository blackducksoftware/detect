package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
import java.util.Arrays;

import org.jetbrains.annotations.NotNull;

import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;
import com.blackduck.integration.detectable.util.graph.GraphAssert;

/** detect.pixi.environment=default,test, detect.pixi.platform=win-64,osx-arm64,linux-64: all 6 pairs. */
public class PixiCliEnvironmentAndPlatformListTest extends DetectableFunctionalTest {
    public PixiCliEnvironmentAndPlatformListTest() throws IOException {
        super("pixi-lists");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, ALL_ENVIRONMENTS, ALL_PLATFORMS);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Arrays.asList(DEFAULT, TEST), Arrays.asList(WIN_64, OSX_ARM64, LINUX_64));
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, PIXI_RESOLVER, options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        assertCodeLocationIds(extraction);

        GraphAssert testGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(1).getDependencyGraph());
        testGraph.hasRootSize(6);
        testGraph.hasRootDependency(numpy(WIN_64));
        testGraph.hasRootDependency(numpy(LINUX_64));
        testGraph.hasRootDependency(numpy(OSX_ARM64));
        testGraph.hasRootDependency(PYTEST);
        testGraph.hasRootDependency(RICH);
    }
}
