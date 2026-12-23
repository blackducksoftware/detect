package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.blackduck.integration.bdio.graph.BasicDependencyGraph;
import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.ExecutableUtils;
import com.blackduck.integration.detectable.detectable.codelocation.CodeLocation;
import com.blackduck.integration.detectable.detectable.executable.DetectableExecutableRunner;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiInfo;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiListElement;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiTreeNode;
import com.blackduck.integration.detectable.detectables.pixi.parser.PixiParser;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.util.ToolVersionLogger;
import com.blackduck.integration.executable.ExecutableOutput;

/**
 * Reads the dependency graph of every environment of a pixi workspace from its lock file, using
 * {@code pixi info}, {@code pixi list} and {@code pixi tree}. Produces one code location per environment, with the
 * environment's platforms merged.
 * <p>
 * Every pixi command runs with {@code --locked --no-install}: pixi never re-solves, never rewrites pixi.lock and never
 * creates a .pixi directory, and a lock file that is out of date with the manifest fails the extraction.
 */
public class PixiCliExtractor {
    private final Logger logger = LoggerFactory.getLogger(this.getClass());
    private final DetectableExecutableRunner executableRunner;
    private final PixiParser pixiParser;
    private final ExternalIdFactory externalIdFactory;
    private final ToolVersionLogger toolVersionLogger;

    public PixiCliExtractor(DetectableExecutableRunner executableRunner, PixiParser pixiParser, ExternalIdFactory externalIdFactory, ToolVersionLogger toolVersionLogger) {
        this.executableRunner = executableRunner;
        this.pixiParser = pixiParser;
        this.externalIdFactory = externalIdFactory;
        this.toolVersionLogger = toolVersionLogger;
    }

    public Extraction extract(File sourceDirectory, ExecutableTarget pixiExe, PixiCliOptions options) {
        try {
            toolVersionLogger.log(sourceDirectory, pixiExe);
            String manifestPath = sourceDirectory.getAbsolutePath();

            PixiInfo info = pixiParser.parseInfo(run(sourceDirectory, pixiExe, "info", "--json", "--manifest-path", manifestPath));
            if (info.environments.isEmpty()) {
                return Extraction.failure("'pixi info' reported no environments for " + manifestPath + ".");
            }

            List<String> requestedEnvironments = options.getEnvironments();
            List<String> unknownEnvironments = requestedEnvironments.stream().filter(requested -> info.environments.stream().noneMatch(environment -> requested.equals(environment.name))).collect(Collectors.toList());
            if (!unknownEnvironments.isEmpty()) {
                return Extraction.failure(String.format(
                    "Pixi environment(s) %s (detect.pixi.environment) not found. Valid environments: %s.",
                    quoted(unknownEnvironments), info.environments.stream().map(environment -> environment.name).collect(Collectors.joining(", "))
                ));
            }

            List<String> requestedPlatforms = options.getPlatforms();
            List<String> validPlatforms = validPlatforms(info, requestedEnvironments);
            List<String> unknownPlatforms = requestedPlatforms.stream().filter(requested -> !validPlatforms.contains(requested)).collect(Collectors.toList());
            if (!unknownPlatforms.isEmpty()) {
                return Extraction.failure(String.format(
                    "Pixi platform(s) %s (detect.pixi.platform) not found%s. Valid platforms: %s.",
                    quoted(unknownPlatforms),
                    requestedEnvironments.isEmpty() ? "" : " in environment(s) " + quoted(requestedEnvironments),
                    String.join(", ", validPlatforms)
                ));
            }

            Map<String, List<String>> platformsByEnvironment = selectPlatforms(info, requestedEnvironments, requestedPlatforms);

            boolean multipleEnvironments = platformsByEnvironment.size() > 1;
            List<CodeLocation> codeLocations = new ArrayList<>();
            for (Map.Entry<String, List<String>> environment : platformsByEnvironment.entrySet()) {
                DependencyGraph graph = new BasicDependencyGraph();
                for (String platform : environment.getValue()) {
                    logger.debug("Reading pixi environment '{}' for platform '{}'.", environment.getKey(), platform);
                    addPlatform(graph, sourceDirectory, pixiExe, manifestPath, environment.getKey(), platform);
                }
                codeLocations.add(createCodeLocation(graph, info, environment.getKey(), multipleEnvironments));
            }
            return Extraction.success(codeLocations);
        } catch (Exception e) {
            return new Extraction.Builder().exception(e).build();
        }
    }

    // The platforms to scan per environment. When platforms are requested, an environment is scanned only for the ones it targets
    // and an environment that targets none of them is left out.
    private Map<String, List<String>> selectPlatforms(PixiInfo info, List<String> requestedEnvironments, List<String> requestedPlatforms) {
        Map<String, List<String>> platformsByEnvironment = new LinkedHashMap<>();
        for (PixiInfo.EnvironmentInfo environment : info.environments) {
            if (!requestedEnvironments.isEmpty() && !requestedEnvironments.contains(environment.name)) {
                continue;
            }
            List<String> platforms = environment.platforms.stream().map(platform -> platform.name)
                .filter(platform -> requestedPlatforms.isEmpty() || requestedPlatforms.contains(platform))
                .collect(Collectors.toList());
            if (platforms.isEmpty() && !requestedPlatforms.isEmpty()) {
                logger.debug("Pixi environment '{}' targets none of the requested platforms {}, skipping it.", environment.name, requestedPlatforms);
                continue;
            }
            platformsByEnvironment.put(environment.name, platforms);
        }
        return platformsByEnvironment;
    }

    // The platform names of the selected environments (all environments when none were requested).
    private List<String> validPlatforms(PixiInfo info, List<String> requestedEnvironments) {
        return info.environments.stream()
            .filter(environment -> requestedEnvironments.isEmpty() || requestedEnvironments.contains(environment.name))
            .flatMap(environment -> environment.platforms.stream())
            .map(platform -> platform.name)
            .distinct()
            .collect(Collectors.toList());
    }

    private String quoted(List<String> names) {
        return names.stream().map(name -> "'" + name + "'").collect(Collectors.joining(", "));
    }

    private void addPlatform(DependencyGraph graph, File directory, ExecutableTarget pixiExe, String manifestPath, String environment, String platform) throws Exception {
        // Flag spelling differs on purpose: 'pixi list' only accepts --platform, 'pixi tree' also accepts -p.
        String listJson = run(directory, pixiExe, "list", "--json", "--locked", "--no-install", "-e", environment, "--platform", platform, "--manifest-path", manifestPath);
        String treeJson = run(directory, pixiExe, "tree", "--json", "--locked", "--no-install", "-e", environment, "-p", platform, "--manifest-path", manifestPath);

        Map<String, PixiListElement> lookup = pixiParser.parseList(listJson);
        List<PixiTreeNode> roots = pixiParser.parseTree(treeJson);
        pixiParser.addToGraph(graph, roots, lookup);
    }

    // Several code locations from one directory need distinct identities, otherwise their code location names collide.
    private CodeLocation createCodeLocation(DependencyGraph graph, PixiInfo info, String environment, boolean multipleEnvironments) {
        if (!multipleEnvironments) {
            return new CodeLocation(graph);
        }
        String projectName = info.projectInfo != null && StringUtils.isNotBlank(info.projectInfo.name) ? info.projectInfo.name : "pixi";
        ExternalId externalId = externalIdFactory.createNameVersionExternalId(Forge.ANACONDA, projectName, environment);
        return new CodeLocation(graph, externalId);
    }

    private String run(File directory, ExecutableTarget pixiExe, String... args) throws Exception {
        ExecutableOutput output = executableRunner.executeSuccessfully(ExecutableUtils.createFromTarget(directory, pixiExe, args));
        return output.getStandardOutput();
    }
}
