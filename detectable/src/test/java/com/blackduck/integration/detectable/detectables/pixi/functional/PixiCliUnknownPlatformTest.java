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

/** detect.pixi.platform=win-64,freebsd-64: fails, naming only freebsd-64. */
public class PixiCliUnknownPlatformTest extends DetectableFunctionalTest {
    public PixiCliUnknownPlatformTest() throws IOException {
        super("pixi-unknown-platform");
    }

    @Override
    protected void setup() throws IOException {
        addWorkspace(this);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        PixiCliOptions options = new PixiCliOptions(Collections.emptyList(), Arrays.asList(WIN_64, "freebsd-64"));
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), options);
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertFalse(extraction.isSuccess());
        Assertions.assertEquals(
            "Pixi platform(s) 'freebsd-64' (detect.pixi.platform) not found. Valid platforms: win-64, linux-64, osx-arm64.",
            extraction.getDescription()
        );
    }
}
