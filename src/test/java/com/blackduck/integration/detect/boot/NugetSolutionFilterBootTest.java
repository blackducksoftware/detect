package com.blackduck.integration.detect.boot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.blackduck.integration.common.util.finder.SimpleFileFinder;
import com.blackduck.integration.configuration.config.PropertyConfiguration;
import com.blackduck.integration.configuration.property.types.path.SimplePathResolver;
import com.blackduck.integration.configuration.source.MapPropertySource;
import com.blackduck.integration.configuration.source.PropertySource;
import com.blackduck.integration.detect.configuration.DetectConfigurationFactory;
import com.blackduck.integration.detect.configuration.DetectInfo;
import com.blackduck.integration.detect.configuration.DetectProperties;
import com.blackduck.integration.detect.configuration.DetectPropertyConfiguration;
import com.blackduck.integration.detect.configuration.DetectUserFriendlyException;
import com.blackduck.integration.detect.configuration.enumeration.ExitCodeType;
import com.blackduck.integration.detect.configuration.help.DetectArgumentStateParser;
import com.blackduck.integration.detect.lifecycle.autonomous.AutonomousManager;
import com.blackduck.integration.detect.lifecycle.boot.DetectBoot;
import com.blackduck.integration.detect.lifecycle.boot.DetectBootFactory;
import com.blackduck.integration.detect.lifecycle.boot.DetectBootResult;
import com.blackduck.integration.detect.tool.cache.InstalledToolManager;
import com.blackduck.integration.detect.workflow.DetectRunId;
import com.blackduck.integration.detect.workflow.discovery.DetectorDiscoveryOutput;
import com.blackduck.integration.detect.workflow.event.EventSystem;
import com.blackduck.integration.detect.workflow.file.DirectoryManager;
import com.blackduck.integration.util.OperatingSystemType;
import com.google.gson.Gson;

class NugetSolutionFilterBootTest {
    private static final String FILTER = DetectProperties.DETECT_NUGET_SOLUTION_FILTER_PATH.getKey();
    private final Gson gson = new Gson();

    @TempDir
    Path tempDir;

    @Test
    void rejectsMissingFilterRestoredFromSavedSettings() throws Exception {
        Path source = Files.createDirectory(tempDir.resolve("src"));
        DetectBootResult result = discover(source, Map.of(), Map.of(FILTER, source.resolve("missing.slnf").toString()));
        assertConfigurationFailure(result, "does not exist");
    }

    @ParameterizedTest
    @CsvSource({
        "detect.nuget.included.modules, true", "detect.nuget.excluded.modules, true",
        "detect.nuget.included.modules, false", "detect.nuget.excluded.modules, false"
    })
    void rejectsConflictsBetweenExplicitAndSavedSettings(String moduleKey, boolean savedFilter) throws Exception {
        Path source = Files.createDirectory(tempDir.resolve("src"));
        Map<String, String> filter = Map.of(FILTER, Files.createFile(source.resolve("chosen.slnf")).toString());
        Map<String, String> modules = Map.of(moduleKey, "OtherProject");
        DetectBootResult result = savedFilter ? discover(source, modules, filter) : discover(source, filter, modules);
        assertConfigurationFailure(result, "found: " + moduleKey);
    }

    @Test
    void acceptsExplicitFilterOverStaleSavedPathAndDiscoversOtherDetectorsNormally() throws Exception {
        Path source = Files.createDirectory(tempDir.resolve("src"));
        Path filter = Files.createFile(source.resolve("chosen.slnf"));
        Files.createFile(source.resolve("full.sln"));
        Path nested = Files.createDirectory(source.resolve("nested"));
        Files.createFile(nested.resolve("composer.json"));
        Files.createFile(nested.resolve("composer.lock"));

        DetectBootResult result = discover(source, Map.of(
            FILTER, filter.toString(), "detect.detector.search.depth", "1", "detect.detector.search.continue", "true"
        ), Map.of(FILTER, source.resolve("stale.slnf").toString()));

        assertEquals(DetectBootResult.BootType.EXIT, result.getBootType(), result.getException().toString());
        try (Reader reader = Files.newBufferedReader(tempDir.resolve("out/detect-discovery-output.json"))) {
            DetectorDiscoveryOutput output = gson.fromJson(reader, DetectorDiscoveryOutput.class);
            assertTrue(output.applicableDetectors.stream()
                .anyMatch(hit -> "NUGET".equals(hit.detectorType) && "chosen.slnf".equals(hit.triggeredBy)));
            assertTrue(output.applicableDetectors.stream()
                .anyMatch(hit -> "PACKAGIST".equals(hit.detectorType) && nested.toString().equals(hit.foundInDirectory)));
        }
    }

    private DetectBootResult discover(Path source, Map<String, String> explicit, Map<String, String> saved) throws Exception {
        Path output = tempDir.resolve("out");
        Map<String, String> properties = new HashMap<>(explicit);
        properties.put("detect.source.path", source.toString());
        properties.put("detect.output.path", output.toString());
        properties.put("detect.discovery.output.path", output.toString());
        properties.put("detect.autonomous.scan.enabled", "true");
        properties.put("detect.included.detector.types", "NUGET,PACKAGIST");
        List<PropertySource> sources = List.of(new MapPropertySource("test", properties));
        EventSystem events = new EventSystem();
        DetectInfo info = new DetectInfo("test", OperatingSystemType.determineFromSystem(), "test");
        DetectBootFactory factory = new DetectBootFactory(DetectRunId.createDefault(), info, gson, events, new SimpleFileFinder());

        DetectPropertyConfiguration config = new DetectPropertyConfiguration(
            new PropertyConfiguration(sources, Collections.emptySortedMap()), new SimplePathResolver()
        );
        DirectoryManager directories = factory.createDirectoryManager(new DetectConfigurationFactory(config, gson));
        AutonomousManager previousRun = new AutonomousManager(directories, config, true, new TreeMap<>());
        previousRun.getScanSettingsModel().getDetectorTypeWithName("NUGET").getDetectorProperties().putAll(saved);
        previousRun.writeScanSettingsModelToTarget();

        DetectBoot boot = new DetectBoot(
            events, gson, factory, new DetectArgumentStateParser().parseArgs(new String[] { "--discover" }), sources, new InstalledToolManager()
        );
        return boot.boot(info.getDetectVersion(), info.getBuildDateString()).orElseThrow(AssertionError::new);
    }

    private static void assertConfigurationFailure(DetectBootResult result, String expectedMessage) {
        assertEquals(DetectBootResult.BootType.EXCEPTION, result.getBootType());
        Exception exception = result.getException().orElseThrow(AssertionError::new);
        assertTrue(exception instanceof DetectUserFriendlyException);
        assertEquals(ExitCodeType.FAILURE_CONFIGURATION, ((DetectUserFriendlyException) exception).getExitCodeType());
        assertTrue(exception.getMessage().contains(expectedMessage), exception.getMessage());
    }
}
