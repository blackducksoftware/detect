package com.blackduck.integration.detectable.detectables.npm.lockfile.functional;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.annotations.FunctionalTest;
import com.blackduck.integration.detectable.detectable.util.EnumListFilter;
import com.blackduck.integration.detectable.detectables.npm.NpmDependencyType;
import com.blackduck.integration.detectable.detectables.npm.lockfile.parse.NpmLockFileProjectIdTransformer;
import com.blackduck.integration.detectable.detectables.npm.lockfile.parse.NpmLockfileGraphTransformer;
import com.blackduck.integration.detectable.detectables.npm.lockfile.parse.NpmLockfilePackager;
import com.blackduck.integration.detectable.detectables.npm.lockfile.result.NpmPackagerResult;
import com.blackduck.integration.detectable.util.FunctionalTestFiles;
import com.blackduck.integration.detectable.util.graph.GraphAssert;

/**
 * npm flags a package "devOptional": true when it is needed only by dev dependencies and optional dependencies.
 * npm omits it only with --omit=dev --omit=optional, so Detect must exclude it only when BOTH DEV and OPTIONAL are excluded.
 */
@FunctionalTest
public class NpmDevOptionalExclusionTest {
    // prod: no flag in the lockfile
    ExternalId ws;
    ExternalId less;
    // flagged "dev"
    ExternalId supportsColor;
    // flagged "optional"
    ExternalId leftPad;
    // flagged "devOptional" only
    ExternalId mime;
    ExternalId nodeGypBuild;
    // flagged "devOptional" and "peer"
    ExternalId utf8Validate;
    ExternalId bufferutil;
    String packageJsonText;
    String packageLockText;

    @BeforeEach
    void setup() {
        packageJsonText = FunctionalTestFiles.asString("/npm/dev-optional-exclusion-test/package.json");
        packageLockText = FunctionalTestFiles.asString("/npm/dev-optional-exclusion-test/package-lock.json");

        ExternalIdFactory externalIdFactory = new ExternalIdFactory();
        ws = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "ws", "8.18.0");
        less = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "less", "4.2.0");
        supportsColor = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "supports-color", "8.1.1");
        leftPad = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "left-pad", "1.3.0");
        mime = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "mime", "1.6.0");
        nodeGypBuild = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "node-gyp-build", "4.8.4");
        utf8Validate = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "utf-8-validate", "6.0.4");
        bufferutil = externalIdFactory.createNameVersionExternalId(Forge.NPMJS, "bufferutil", "4.0.8");
    }

    private NpmLockfilePackager createPackager(NpmDependencyType... excludedTypes) {
        ExternalIdFactory externalIdFactory = new ExternalIdFactory();

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        NpmLockfileGraphTransformer graphTransformer = new NpmLockfileGraphTransformer(EnumListFilter.fromExcluded(excludedTypes));
        NpmLockFileProjectIdTransformer projectIdTransformer = new NpmLockFileProjectIdTransformer(gson, externalIdFactory);
        return new NpmLockfilePackager(gson, externalIdFactory, projectIdTransformer, graphTransformer);
    }

    @Test
    public void testDevOptionalNotExistsWhenDevAndOptionalExcluded() throws IOException {
        NpmPackagerResult result = createPackager(NpmDependencyType.DEV, NpmDependencyType.OPTIONAL).parseAndTransform(null, packageJsonText, packageLockText);
        GraphAssert graphAssert = new GraphAssert(Forge.NPMJS, result.getCodeLocation().getDependencyGraph());
        graphAssert.hasDependency(ws);
        graphAssert.hasDependency(less);
        graphAssert.hasNoDependency(supportsColor);
        graphAssert.hasNoDependency(leftPad);
        graphAssert.hasNoDependency(mime);
        graphAssert.hasNoDependency(nodeGypBuild);
        graphAssert.hasNoDependency(utf8Validate);
        graphAssert.hasNoDependency(bufferutil);
        graphAssert.hasRootSize(3);
    }

    @Test
    public void testDevOptionalNotExistsWhenDevPeerAndOptionalExcluded() throws IOException {
        NpmPackagerResult result = createPackager(NpmDependencyType.DEV, NpmDependencyType.PEER, NpmDependencyType.OPTIONAL).parseAndTransform(null, packageJsonText, packageLockText);
        GraphAssert graphAssert = new GraphAssert(Forge.NPMJS, result.getCodeLocation().getDependencyGraph());
        graphAssert.hasDependency(ws);
        graphAssert.hasDependency(less);
        graphAssert.hasNoDependency(supportsColor);
        graphAssert.hasNoDependency(leftPad);
        graphAssert.hasNoDependency(mime);
        graphAssert.hasNoDependency(nodeGypBuild);
        graphAssert.hasNoDependency(utf8Validate);
        graphAssert.hasNoDependency(bufferutil);
        graphAssert.hasRootSize(3);
    }

    @Test
    public void testDevOptionalExistsWhenOnlyDevExcluded() throws IOException {
        NpmPackagerResult result = createPackager(NpmDependencyType.DEV).parseAndTransform(null, packageJsonText, packageLockText);
        GraphAssert graphAssert = new GraphAssert(Forge.NPMJS, result.getCodeLocation().getDependencyGraph());
        graphAssert.hasDependency(ws);
        graphAssert.hasDependency(less);
        graphAssert.hasNoDependency(supportsColor);
        graphAssert.hasDependency(leftPad);
        graphAssert.hasDependency(mime);
        graphAssert.hasDependency(nodeGypBuild);
        graphAssert.hasDependency(utf8Validate);
        graphAssert.hasDependency(bufferutil);
        graphAssert.hasRootSize(4);
    }

    @Test
    public void testDevOptionalExistsWhenOnlyOptionalExcluded() throws IOException {
        NpmPackagerResult result = createPackager(NpmDependencyType.OPTIONAL).parseAndTransform(null, packageJsonText, packageLockText);
        GraphAssert graphAssert = new GraphAssert(Forge.NPMJS, result.getCodeLocation().getDependencyGraph());
        graphAssert.hasDependency(ws);
        graphAssert.hasDependency(less);
        graphAssert.hasDependency(supportsColor);
        graphAssert.hasNoDependency(leftPad);
        graphAssert.hasDependency(mime);
        graphAssert.hasDependency(nodeGypBuild);
        graphAssert.hasDependency(utf8Validate);
        graphAssert.hasDependency(bufferutil);
        graphAssert.hasRootSize(7);
    }

    @Test
    public void testDevOptionalExistsWhenNothingExcluded() throws IOException {
        NpmPackagerResult result = createPackager().parseAndTransform(null, packageJsonText, packageLockText);
        GraphAssert graphAssert = new GraphAssert(Forge.NPMJS, result.getCodeLocation().getDependencyGraph());
        graphAssert.hasDependency(ws);
        graphAssert.hasDependency(less);
        graphAssert.hasDependency(supportsColor);
        graphAssert.hasDependency(leftPad);
        graphAssert.hasDependency(mime);
        graphAssert.hasDependency(nodeGypBuild);
        graphAssert.hasDependency(utf8Validate);
        graphAssert.hasDependency(bufferutil);
        graphAssert.hasRootSize(8);
    }
}
