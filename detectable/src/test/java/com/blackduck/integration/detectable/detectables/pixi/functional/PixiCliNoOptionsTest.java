package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;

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
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), PixiCliOptions.scanEverything());
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(2, extraction.getCodeLocations().size());
        Assertions.assertEquals(codeLocationId(DEFAULT), extraction.getCodeLocations().get(0).getExternalId().orElse(null));
        Assertions.assertEquals(codeLocationId(TEST), extraction.getCodeLocations().get(1).getExternalId().orElse(null));

        GraphAssert defaultGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());
        defaultGraph.hasRootSize(4);
        defaultGraph.hasRootDependency(numpy(WIN_64));
        defaultGraph.hasRootDependency(numpy(LINUX_64));
        defaultGraph.hasRootDependency(numpy(OSX_ARM64));
        defaultGraph.hasRootDependency(REQUESTS);
        defaultGraph.hasNoDependency(PYTEST);
        defaultGraph.hasNoDependency(RICH);

        GraphAssert testGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(1).getDependencyGraph());
        testGraph.hasRootSize(6);
        testGraph.hasRootDependency(PYTEST);
        testGraph.hasRootDependency(RICH);
    }
}
