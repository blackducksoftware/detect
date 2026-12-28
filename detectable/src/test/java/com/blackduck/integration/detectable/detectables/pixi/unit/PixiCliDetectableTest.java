package com.blackduck.integration.detectable.detectables.pixi.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.blackduck.integration.common.util.finder.SimpleFileFinder;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectable.executable.DetectableExecutableRunner;
import com.blackduck.integration.detectable.detectable.executable.resolver.PixiResolver;
import com.blackduck.integration.detectable.detectable.result.DetectableResult;
import com.blackduck.integration.detectable.detectable.result.PixiExecutableVersionMismatchResult;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliDetectable;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliExtractor;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.util.ExecutableOutputUtil;

class PixiCliDetectableTest {
    @TempDir
    File dir;

    private PixiCliDetectable detectable(PixiResolver resolver, DetectableExecutableRunner runner) {
        return new PixiCliDetectable(new DetectableEnvironment(dir), new SimpleFileFinder(), resolver, runner, mock(PixiCliExtractor.class), PixiCliOptions.scanEverything());
    }

    // applicable() never resolves or runs pixi.
    private PixiCliDetectable detectable() {
        return detectable(mock(PixiResolver.class), mock(DetectableExecutableRunner.class));
    }

    private PixiCliDetectable detectableWithVersionOutput(String versionOutput) throws Exception {
        PixiResolver resolver = mock(PixiResolver.class);
        DetectableExecutableRunner runner = mock(DetectableExecutableRunner.class);
        when(resolver.resolvePixi()).thenReturn(ExecutableTarget.forCommand("pixi"));
        when(runner.executeSuccessfully(any())).thenReturn(ExecutableOutputUtil.success(versionOutput));
        return detectable(resolver, runner);
    }

    private void write(String name, String content) throws IOException {
        Files.write(new File(dir, name).toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    // applicable()

    @Test
    void applicableWithPixiToml() throws Exception {
        write("pixi.toml", "[workspace]\nname = \"x\"\n");
        write("pixi.lock", "version: 6\n");
        assertTrue(detectable().applicable().getPassed());
    }

    @Test
    void applicableWithPyprojectWorkspaceSection() throws Exception {
        write("pyproject.toml", "[tool.pixi.workspace]\nchannels = [\"conda-forge\"]\n");
        write("pixi.lock", "version: 6\n");
        assertTrue(detectable().applicable().getPassed());
    }

    @Test
    void applicableWithPyprojectLegacyProjectSection() throws Exception {
        write("pyproject.toml", "[tool.pixi.project]\nchannels = [\"conda-forge\"]\n");
        write("pixi.lock", "version: 6\n");
        assertTrue(detectable().applicable().getPassed());
    }

    @Test
    void notApplicableWithoutFiles() throws Exception {
        assertFalse(detectable().applicable().getPassed());
    }

    @Test
    void notApplicableWhenPyprojectHasNoPixiSection() throws Exception {
        write("pyproject.toml", "[project]\nname = \"x\"\n");
        assertFalse(detectable().applicable().getPassed());
    }

    @Test
    void notApplicableWithManifestButNoLockFile() throws Exception {
        write("pixi.toml", "[workspace]\nname = \"x\"\n");
        assertFalse(detectable().applicable().getPassed());
    }

    @Test
    void notApplicableWithPyprojectPixiSectionButNoLockFile() throws Exception {
        write("pyproject.toml", "[tool.pixi.workspace]\nchannels = [\"conda-forge\"]\n");
        assertFalse(detectable().applicable().getPassed());
    }

    // extractable()

    @Test
    void extractablePassesAtMinimumVersion() throws Exception {
        assertTrue(detectableWithVersionOutput("pixi 0.85.0").extractable().getPassed());
    }

    @Test
    void extractablePassesAboveMinimumVersion() throws Exception {
        assertTrue(detectableWithVersionOutput("pixi 0.100.2").extractable().getPassed());
    }

    @Test
    void extractableIgnoresPreReleaseSuffix() throws Exception {
        assertTrue(detectableWithVersionOutput("pixi 0.90.1-rc.1").extractable().getPassed());
    }

    @Test
    void extractableFailsBelowMinimumVersion() throws Exception {
        DetectableResult result = detectableWithVersionOutput("pixi 0.84.9").extractable();
        assertFalse(result.getPassed());
        assertTrue(result instanceof PixiExecutableVersionMismatchResult);
    }

    @Test
    void extractableFailsWhenVersionUnparsable() throws Exception {
        DetectableResult result = detectableWithVersionOutput("garbage").extractable();
        assertFalse(result.getPassed());
        assertTrue(result instanceof PixiExecutableVersionMismatchResult);
    }

    @Test
    void extractableFailsWhenVersionNotNumeric() throws Exception {
        DetectableResult result = detectableWithVersionOutput("pixi abc").extractable();
        assertFalse(result.getPassed());
        assertTrue(result instanceof PixiExecutableVersionMismatchResult);
    }

    @Test
    void extractableFailsWhenVersionCommandThrows() throws Exception {
        PixiResolver resolver = mock(PixiResolver.class);
        DetectableExecutableRunner runner = mock(DetectableExecutableRunner.class);
        when(resolver.resolvePixi()).thenReturn(ExecutableTarget.forCommand("pixi"));
        when(runner.executeSuccessfully(any())).thenThrow(new IllegalStateException("boom"));

        DetectableResult result = detectable(resolver, runner).extractable();
        assertFalse(result.getPassed());
        assertTrue(result instanceof PixiExecutableVersionMismatchResult);
    }

    @Test
    void extractableFailsWhenExecutableNotFound() throws Exception {
        PixiResolver resolver = mock(PixiResolver.class);
        DetectableExecutableRunner runner = mock(DetectableExecutableRunner.class);
        when(resolver.resolvePixi()).thenReturn(null);

        DetectableResult result = detectable(resolver, runner).extractable();
        assertFalse(result.getPassed());
        assertFalse(result instanceof PixiExecutableVersionMismatchResult);
    }
}
