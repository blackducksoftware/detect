package com.blackduck.integration.detect.workflow.bdio.aggregation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.blackduck.integration.bdio.model.BdioId;
import com.blackduck.integration.bdio.model.externalid.ExternalId;

/**
 * Same component as the ExternalId it wraps, but a separate node with its own BDIO @id.
 * Lets the aggregate graph keep one node per project when the same component has different children in each.
 */
public class VariantExternalId extends ExternalId {
    private final ExternalId original;
    private final String variantTag;

    public VariantExternalId(ExternalId original, String variantTag) {
        super(original.getForge());
        this.original = original;
        this.variantTag = variantTag;
    }

    @Override
    public BdioId createBdioId() {
        List<String> pieces = new ArrayList<>();
        pieces.add(original.getForge().toString());
        pieces.addAll(Arrays.asList(original.getExternalIdPieces()));
        pieces.add("variant-" + variantTag);
        return BdioId.createFromPieces(pieces);
    }

    @Override
    public String createExternalId() {
        return original.createExternalId();
    }

    @Override
    public String[] getExternalIdPieces() {
        return original.getExternalIdPieces();
    }

    @Override
    public String getLayer() {
        return original.getLayer();
    }

    @Override
    public String getGroup() {
        return original.getGroup();
    }

    @Override
    public String getName() {
        return original.getName();
    }

    @Override
    public String getVersion() {
        return original.getVersion();
    }

    @Override
    public String getArchitecture() {
        return original.getArchitecture();
    }

    @Override
    public String[] getModuleNames() {
        return original.getModuleNames();
    }

    @Override
    public String getPath() {
        return original.getPath();
    }

    @Override
    public int hashCode() {
        return Objects.hash(original, variantTag);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof VariantExternalId && original.equals(((VariantExternalId) obj).original) && variantTag.equals(((VariantExternalId) obj).variantTag);
    }

    @Override
    public String toString() {
        return original + " (variant " + variantTag + ")";
    }
}
