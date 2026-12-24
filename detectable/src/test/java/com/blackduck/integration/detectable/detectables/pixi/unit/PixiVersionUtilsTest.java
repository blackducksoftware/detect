package com.blackduck.integration.detectable.detectables.pixi.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.blackduck.integration.detectable.detectables.pixi.PixiVersionUtils;

class PixiVersionUtilsTest {
    @Test
    void parsesVersionFromPixiOutput() {
        assertEquals("0.86.0", PixiVersionUtils.parseVersion("pixi 0.86.0\n").orElse(null));
    }

    @Test
    void parsesVersionWithPreReleaseSuffix() {
        assertEquals("0.90.1", PixiVersionUtils.parseVersion("pixi 0.90.1-rc.1").orElse(null));
    }

    @Test
    void returnsEmptyWithoutNumericVersion() {
        assertFalse(PixiVersionUtils.parseVersion("pixi abc").isPresent());
        assertFalse(PixiVersionUtils.parseVersion("garbage").isPresent());
        assertFalse(PixiVersionUtils.parseVersion("").isPresent());
    }

    @Test
    void sanitizesVersion() {
        assertEquals("0.90.1", PixiVersionUtils.sanitizeVersion("0.90.1-rc.1"));
        assertEquals("0.86.0", PixiVersionUtils.sanitizeVersion("0.86.0+build.5"));
    }

    @Test
    void comparesNumerically() {
        assertTrue(PixiVersionUtils.isAtLeast("0.85.0", "0.85.0"));
        assertTrue(PixiVersionUtils.isAtLeast("0.100.0", "0.85.0"));
        assertTrue(PixiVersionUtils.isAtLeast("1.0.0", "0.85.0"));
        assertFalse(PixiVersionUtils.isAtLeast("0.84.9", "0.85.0"));
        assertFalse(PixiVersionUtils.isAtLeast("0.9.0", "0.85.0"));
    }
}
