package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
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

/** detect.pixi.platform=linux-64: both environments, that platform only. */
public class PixiCliSinglePlatformTest extends DetectableFunctionalTest {
    public PixiCliSinglePlatformTest() throws IOException {
        super("pixi-platform");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, ALL_ENVIRONMENTS, Collections.singletonList(LINUX_64));
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Collections.emptyList(), Collections.singletonList(LINUX_64));
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(2, extraction.getCodeLocations().size());

        GraphAssert defaultGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());
        defaultGraph.hasRootSize(2);
        defaultGraph.hasRootDependency(numpy(LINUX_64));
        defaultGraph.hasRootDependency(REQUESTS);
        defaultGraph.hasNoDependency(numpy(WIN_64));
        defaultGraph.hasNoDependency(numpy(OSX_ARM64));

        GraphAssert testGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(1).getDependencyGraph());
        testGraph.hasRootSize(4);
        testGraph.hasRootDependency(numpy(LINUX_64));
        testGraph.hasRootDependency(PYTEST);
        testGraph.hasRootDependency(RICH);
        testGraph.hasNoDependency(numpy(WIN_64));
    }
}
