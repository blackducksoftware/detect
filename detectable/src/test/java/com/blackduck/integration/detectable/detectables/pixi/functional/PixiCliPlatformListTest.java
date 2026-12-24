package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;
import com.blackduck.integration.detectable.util.graph.GraphAssert;

/** detect.pixi.platform=win-64,linux-64: both environments, no osx-arm64. */
public class PixiCliPlatformListTest extends DetectableFunctionalTest {
    public PixiCliPlatformListTest() throws IOException {
        super("pixi-platform-list");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, ALL_ENVIRONMENTS, Arrays.asList(WIN_64, LINUX_64));
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Collections.emptyList(), Arrays.asList(WIN_64, LINUX_64));
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(2, extraction.getCodeLocations().size());

        GraphAssert defaultGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());
        defaultGraph.hasRootSize(3);
        defaultGraph.hasRootDependency(numpy(WIN_64));
        defaultGraph.hasRootDependency(numpy(LINUX_64));
        defaultGraph.hasRootDependency(REQUESTS);
        defaultGraph.hasNoDependency(numpy(OSX_ARM64));

        GraphAssert testGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(1).getDependencyGraph());
        testGraph.hasRootSize(5);
        testGraph.hasRootDependency(numpy(WIN_64));
        testGraph.hasRootDependency(numpy(LINUX_64));
        testGraph.hasNoDependency(numpy(OSX_ARM64));
    }
}
