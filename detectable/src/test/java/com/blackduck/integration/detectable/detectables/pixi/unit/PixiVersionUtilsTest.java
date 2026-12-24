package com.blackduck.integration.detectable.detectables.pixi.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import com.blackduck.integration.detectable.detectables.pixi.PixiVersionUtils;

class PixiVersionUtilsTest {
    @Test
    void parsesVersionFromPixiOutput() {
        assertEquals("0.85.0", PixiVersionUtils.parseVersion("pixi 0.85.0\n").orElse(null));
    }

    @Test
    void parsesVersionWithPreReleaseSuffix() {
        assertEquals("0.90.1", PixiVersionUtils.parseVersion("pixi 0.90.1-rc.1").orElse(null));
    }

    @Test
    void returnsEmptyForGarbage() {
        assertFalse(PixiVersionUtils.parseVersion("command not found").isPresent());
        assertFalse(PixiVersionUtils.parseVersion("").isPresent());
    }
}
