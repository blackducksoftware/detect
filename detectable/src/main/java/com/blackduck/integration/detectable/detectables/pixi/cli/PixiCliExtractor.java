package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    public Extraction extract(File sourceDirectory, ExecutableTarget pixiExe) {
        try {
            toolVersionLogger.log(sourceDirectory, pixiExe);
            String manifestPath = sourceDirectory.getAbsolutePath();

            PixiInfo info = pixiParser.parseInfo(run(sourceDirectory, pixiExe, "info", "--json", "--manifest-path", manifestPath));
            if (info.environments.isEmpty()) {
                return Extraction.failure("'pixi info' reported no environments for " + manifestPath + ".");
            }

            boolean multipleEnvironments = info.environments.size() > 1;
            List<CodeLocation> codeLocations = new ArrayList<>();
            for (PixiInfo.EnvironmentInfo environment : info.environments) {
                DependencyGraph graph = new BasicDependencyGraph();
                for (PixiInfo.PlatformInfo platform : environment.platforms) {
                    logger.debug("Reading pixi environment '{}' for platform '{}'.", environment.name, platform.name);
                    addPlatform(graph, sourceDirectory, pixiExe, manifestPath, environment.name, platform.name);
                }
                codeLocations.add(createCodeLocation(graph, info, environment.name, multipleEnvironments));
            }
            return Extraction.success(codeLocations);
        } catch (Exception e) {
            return new Extraction.Builder().exception(e).build();
        }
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
