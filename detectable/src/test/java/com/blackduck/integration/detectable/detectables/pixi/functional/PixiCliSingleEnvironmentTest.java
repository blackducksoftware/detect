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

/** detect.pixi.environment=test: that environment only, all platforms. */
public class PixiCliSingleEnvironmentTest extends DetectableFunctionalTest {
    public PixiCliSingleEnvironmentTest() throws IOException {
        super("pixi-environment");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
        addEnvironmentPlatforms(this, Collections.singletonList(TEST), ALL_PLATFORMS);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Collections.singletonList(TEST), Collections.emptyList());
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, PIXI_RESOLVER, options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        GraphAssert graphAssert = assertSingleCodeLocation(extraction);
        // pytest (noarch) and rich (PyPI) are one component across platforms.
        graphAssert.hasRootSize(6);
        graphAssert.hasRootDependency(numpy(WIN_64));
        graphAssert.hasRootDependency(numpy(LINUX_64));
        graphAssert.hasRootDependency(numpy(OSX_ARM64));
        graphAssert.hasRootDependency(REQUESTS);
        graphAssert.hasRootDependency(PYTEST);
        graphAssert.hasRootDependency(RICH);
    }
}
