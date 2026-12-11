package com.blackduck.integration.detectable.detectables.pixi.model;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.annotations.SerializedName;

/**
 * The parts of {@code pixi info --json} that Detect uses: the workspace name and each environment's platforms.
 */
public class PixiInfo {
    @SerializedName("project_info")
    public ProjectInfo projectInfo;

    @SerializedName("environments_info")
    public List<EnvironmentInfo> environments = new ArrayList<>();

    public static class ProjectInfo {
        @SerializedName("name")
        public String name;

        @SerializedName("version")
        public String version;
    }

    public static class EnvironmentInfo {
        @SerializedName("name")
        public String name;

        @SerializedName("platforms")
        public List<PlatformInfo> platforms = new ArrayList<>();
    }

    public static class PlatformInfo {
        // The platform name (not the subdir) is what pixi's --platform flag expects; named platforms can share a subdir.
        @SerializedName("name")
        public String name;

        @SerializedName("subdir")
        public String subdir;
    }
}
