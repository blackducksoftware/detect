package com.blackduck.integration.detectable.detectables.pixi.functional;

import static com.blackduck.integration.detectable.detectables.pixi.functional.PixiCliTestHelper.*;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;

/** detect.pixi.environment=default,prod: fails, naming only prod. */
public class PixiCliUnknownEnvironmentTest extends DetectableFunctionalTest {
    public PixiCliUnknownEnvironmentTest() throws IOException {
        super("pixi-unknown-environment");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Arrays.asList(DEFAULT, "prod"), Collections.emptyList());
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertFalse(extraction.isSuccess());
        Assertions.assertEquals(
            "Pixi environment(s) 'prod' (detect.pixi.environment) not found. Valid environments: default, test.",
            extraction.getDescription()
        );
    }
}
