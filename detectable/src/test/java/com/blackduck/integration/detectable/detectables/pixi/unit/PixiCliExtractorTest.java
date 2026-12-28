package com.blackduck.integration.detectable.detectables.pixi.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectable.executable.DetectableExecutableRunner;
import com.blackduck.integration.detectable.detectable.executable.ExecutableFailedException;
import com.blackduck.integration.detectable.detectables.conda.parser.CondaDependencyCreator;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliExtractor;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.detectables.pixi.parser.PixiDependencyCreator;
import com.blackduck.integration.detectable.detectables.pixi.parser.PixiParser;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.util.ExecutableOutputUtil;
import com.blackduck.integration.detectable.util.ToolVersionLogger;
import com.blackduck.integration.executable.Executable;
import com.blackduck.integration.executable.ExecutableOutput;
import com.google.gson.Gson;

class PixiCliExtractorTest {
    private static final String INFO = "{\"project_info\":{\"name\":\"ws\"},\"environments_info\":["
        + "{\"name\":\"default\",\"platforms\":[{\"name\":\"win-64\",\"subdir\":\"win-64\"},{\"name\":\"linux-64\",\"subdir\":\"linux-64\"}]},"
        + "{\"name\":\"test\",\"platforms\":[{\"name\":\"win-64\",\"subdir\":\"win-64\"}]}]}";
    private static final String LIST = "[{\"name\":\"zlib\",\"version\":\"1.3\",\"build\":\"h_0\",\"kind\":\"conda\",\"subdir\":\"win-64\",\"url\":\"https://c\"}]";
    private static final String TREE = "[{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"dependencies\":[]}]";

    private final List<List<String>> commands = new ArrayList<>();

    // Mirrors what the user types: comma-separated names, null for a property that is not set.
    private static PixiCliOptions options(String environments, String platforms) {
        return new PixiCliOptions(split(environments), split(platforms));
    }

    private static List<String> split(String commaSeparated) {
        return commaSeparated == null ? Collections.emptyList() : Arrays.asList(commaSeparated.split(",", -1));
    }

    private PixiCliExtractor extractor(String info) throws Exception {
        DetectableExecutableRunner runner = mock(DetectableExecutableRunner.class);
        when(runner.executeSuccessfully(any())).thenAnswer(invocation -> {
            Executable executable = invocation.getArgument(0);
            List<String> command = executable.getCommandWithArguments();
            commands.add(command);
            String sub = command.get(1);
            String out = "info".equals(sub) ? info : "list".equals(sub) ? LIST : TREE;
            return ExecutableOutputUtil.success(out);
        });
        return extractor(runner);
    }

    private static PixiCliExtractor extractor(DetectableExecutableRunner runner) {
        PixiParser parser = new PixiParser(new Gson(), new PixiDependencyCreator(new CondaDependencyCreator(new ExternalIdFactory())));
        return new PixiCliExtractor(runner, parser, new ExternalIdFactory(), mock(ToolVersionLogger.class));
    }

    private Extraction extract(PixiCliOptions options) throws Exception {
        return extract(INFO, options);
    }

    private Extraction extract(String info, PixiCliOptions options) throws Exception {
        return extractor(info).extract(new File("."), ExecutableTarget.forCommand("pixi"), options);
    }

    private List<List<String>> listAndTreeCommands() {
        return new ArrayList<>(commands.subList(1, commands.size()));
    }

    @Test
    void createsOneCodeLocationPerEnvironmentAndRunsEveryPlatformLocked() throws Exception {
        Extraction extraction = extract(PixiCliOptions.scanEverything());

        assertTrue(extraction.isSuccess());
        assertEquals(2, extraction.getCodeLocations().size());
        assertTrue(extraction.getCodeLocations().stream().allMatch(cl -> cl.getExternalId().isPresent()));

        // info + (list, tree) for default/win-64, default/linux-64, test/win-64
        List<List<String>> listAndTree = listAndTreeCommands();
        assertEquals(6, listAndTree.size());
        for (List<String> command : listAndTree) {
            assertTrue(command.contains("--locked"), command.toString());
            assertTrue(command.contains("--no-install"), command.toString());
            assertTrue(command.contains("--manifest-path"), command.toString());
        }
        assertTrue(listAndTree.stream().anyMatch(c -> c.contains("list") && c.contains("--platform") && c.contains("linux-64")));
        assertTrue(listAndTree.stream().anyMatch(c -> c.contains("tree") && c.contains("-p") && c.contains("win-64")));
    }

    @Test
    void singleEnvironmentNeedsNoExternalId() throws Exception {
        String info = "{\"environments_info\":[{\"name\":\"default\",\"platforms\":[{\"name\":\"win-64\",\"subdir\":\"win-64\"}]}]}";
        Extraction extraction = extract(info, PixiCliOptions.scanEverything());

        assertTrue(extraction.isSuccess());
        assertEquals(1, extraction.getCodeLocations().size());
        assertFalse(extraction.getCodeLocations().get(0).getExternalId().isPresent());
    }

    @Test
    void failsWhenNoEnvironments() throws Exception {
        Extraction extraction = extract("{\"environments_info\":[]}", PixiCliOptions.scanEverything());
        assertFalse(extraction.isSuccess());
    }

    @Test
    void failsWhenPixiCommandFails() throws Exception {
        DetectableExecutableRunner runner = mock(DetectableExecutableRunner.class);
        // What the runner throws on a non-zero exit, e.g. a stale lock with --locked.
        ExecutableFailedException failure = new ExecutableFailedException(mock(Executable.class), new ExecutableOutput(1, "", "lock file not up-to-date with the workspace"));
        when(runner.executeSuccessfully(any())).thenThrow(failure);

        assertFalse(extractor(runner).extract(new File("."), ExecutableTarget.forCommand("pixi"), PixiCliOptions.scanEverything()).isSuccess());
    }

    @Test
    void environmentOptionScansOnlyThatEnvironment() throws Exception {
        Extraction extraction = extract(options("test", null));

        assertTrue(extraction.isSuccess());
        assertEquals(1, extraction.getCodeLocations().size());
        assertFalse(extraction.getCodeLocations().get(0).getExternalId().isPresent());
        assertEquals(2, listAndTreeCommands().size());
        assertTrue(listAndTreeCommands().stream().allMatch(c -> c.contains("test") && !c.contains("default")));
    }

    @Test
    void platformOptionScansOnlyThatPlatformAndSkipsEnvironmentsWithoutIt() throws Exception {
        Extraction extraction = extract(options(null, "linux-64"));

        assertTrue(extraction.isSuccess());
        // 'test' has no linux-64, so only 'default' remains
        assertEquals(1, extraction.getCodeLocations().size());
        assertEquals(2, listAndTreeCommands().size());
        assertTrue(listAndTreeCommands().stream().allMatch(c -> c.contains("linux-64") && c.contains("default")));
    }

    @Test
    void environmentAndPlatformOptionsCombine() throws Exception {
        Extraction extraction = extract(options("default", "win-64"));

        assertTrue(extraction.isSuccess());
        assertEquals(1, extraction.getCodeLocations().size());
        assertEquals(2, listAndTreeCommands().size());
        assertTrue(listAndTreeCommands().stream().allMatch(c -> c.contains("default") && c.contains("win-64")));
    }

    @Test
    void platformOptionKeepsEveryEnvironmentThatHasIt() throws Exception {
        Extraction extraction = extract(options(null, "win-64"));

        assertTrue(extraction.isSuccess());
        assertEquals(2, extraction.getCodeLocations().size());
        assertEquals(4, listAndTreeCommands().size());
    }

    @Test
    void unknownEnvironmentFailsAndListsValidNames() throws Exception {
        Extraction extraction = extract(options("prod", null));

        assertFalse(extraction.isSuccess());
        assertTrue(extraction.getDescription().contains("'prod'"), extraction.getDescription());
        assertTrue(extraction.getDescription().contains("detect.pixi.environment"), extraction.getDescription());
        assertTrue(extraction.getDescription().contains("default, test"), extraction.getDescription());
        // only 'pixi info' ran, nothing was scanned
        assertEquals(1, commands.size());
    }

    @Test
    void unknownPlatformFailsAndListsValidPlatforms() throws Exception {
        Extraction extraction = extract(options(null, "osx-arm64"));

        assertFalse(extraction.isSuccess());
        assertTrue(extraction.getDescription().contains("'osx-arm64'"), extraction.getDescription());
        assertTrue(extraction.getDescription().contains("detect.pixi.platform"), extraction.getDescription());
        assertTrue(extraction.getDescription().contains("win-64, linux-64"), extraction.getDescription());
        assertEquals(1, commands.size());
    }

    @Test
    void platformMissingFromTheChosenEnvironmentFailsAndListsThatEnvironmentsPlatforms() throws Exception {
        Extraction extraction = extract(options("test", "linux-64"));

        assertFalse(extraction.isSuccess());
        assertTrue(extraction.getDescription().contains("environment(s) 'test'"), extraction.getDescription());
        assertTrue(extraction.getDescription().contains("Valid platforms: win-64."), extraction.getDescription());
    }

    @Test
    void commaSeparatedEnvironmentsAndPlatformsScanEachEnvironmentForThePlatformsItTargets() throws Exception {
        Extraction extraction = extract(options("default,test", "win-64,linux-64"));

        assertTrue(extraction.isSuccess());
        assertEquals(2, extraction.getCodeLocations().size());
        // default: win-64 + linux-64, test: win-64 only (no linux-64), nothing for any other platform
        assertEquals(6, listAndTreeCommands().size());
        assertEquals(2, listAndTreeCommands().stream().filter(c -> c.contains("test")).count());
    }

    @Test
    void oneUnknownEnvironmentInTheListFailsAndOnlyNamesTheUnknownOne() throws Exception {
        Extraction extraction = extract(options("default,prod", null));

        assertFalse(extraction.isSuccess());
        assertTrue(extraction.getDescription().contains("'prod'"), extraction.getDescription());
        assertFalse(extraction.getDescription().contains("'default'"), extraction.getDescription());
        assertEquals(1, commands.size());
    }

    @Test
    void oneUnknownPlatformInTheListFails() throws Exception {
        Extraction extraction = extract(options(null, "win-64,freebsd-64"));

        assertFalse(extraction.isSuccess());
        assertTrue(extraction.getDescription().contains("'freebsd-64'"), extraction.getDescription());
        assertFalse(extraction.getDescription().contains("'win-64'"), extraction.getDescription());
    }
}
