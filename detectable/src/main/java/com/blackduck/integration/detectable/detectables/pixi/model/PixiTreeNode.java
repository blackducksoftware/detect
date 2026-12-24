package com.blackduck.integration.detectable.detectables.pixi.model;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.annotations.SerializedName;

/**
 * One node of {@code pixi tree --json}. The tree has no build or subdir, so nodes are joined to {@link PixiListElement}.
 */
public class PixiTreeNode {
    @SerializedName("name")
    public String name;

    @SerializedName("version")
    public String version;

    @SerializedName("kind")
    public String kind;

    @SerializedName("dependencies")
    public List<PixiTreeNode> dependencies = new ArrayList<>();
}
