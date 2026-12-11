package com.blackduck.integration.detectable.detectables.pixi.model;

import com.google.gson.annotations.SerializedName;

/**
 * One package of {@code pixi list --json}. Note that pixi calls the conda build string {@code build}.
 */
public class PixiListElement {
    public static final String KIND_CONDA = "conda";
    public static final String KIND_PYPI = "pypi";

    @SerializedName("name")
    public String name;

    @SerializedName("version")
    public String version;

    @SerializedName("build")
    public String build;

    @SerializedName("kind")
    public String kind;

    // noarch or the concrete platform (e.g. win-64). Null for PyPI packages.
    @SerializedName("subdir")
    public String subdir;

    @SerializedName("url")
    public String url;

    public boolean isPypi() {
        return KIND_PYPI.equals(kind);
    }
}
