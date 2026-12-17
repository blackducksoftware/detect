package com.blackduck.integration.detectable.detectables.yarn.parse;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

import com.blackduck.integration.detectable.detectables.yarn.parse.entry.YarnLockEntry;
import com.blackduck.integration.detectable.detectables.yarn.parse.entry.YarnLockEntryId;
import com.blackduck.integration.util.NameVersion;

/**
 * The real npm package behind each yarn.lock entry and descriptor ("alias@npm:real@1.0.0"), taken from the entry's "resolution:".
 * Yarn 1 has no "resolution:", so its alias entries use the package name in the "resolved" tarball URL instead.
 * Other entries (file:, workspace:, git, ...) have no identity, so callers keep their existing behavior.
 */
public class YarnLockResolutionParser {
    private static final String NPM_PROTOCOL = "npm:";
    private static final String PATCH_PROTOCOL = "patch:";
    private static final String NPM_ALIAS_MARKER = "@" + NPM_PROTOCOL;

    private final Map<String, NameVersion> identityByDescriptor;
    private final Map<YarnLockEntry, NameVersion> identityByEntry;

    private YarnLockResolutionParser(Map<String, NameVersion> identityByDescriptor, Map<YarnLockEntry, NameVersion> identityByEntry) {
        this.identityByDescriptor = identityByDescriptor;
        this.identityByEntry = identityByEntry;
    }

    public static YarnLockResolutionParser from(YarnLock yarnLock) {
        Map<String, NameVersion> identityByDescriptor = new HashMap<>();
        Map<YarnLockEntry, NameVersion> identityByEntry = new IdentityHashMap<>();
        for (YarnLockEntry entry : yarnLock.getEntries()) {
            indexEntry(entry, identityByDescriptor, identityByEntry);
        }
        return new YarnLockResolutionParser(identityByDescriptor, identityByEntry);
    }

    private static void indexEntry(YarnLockEntry entry, Map<String, NameVersion> identityByDescriptor, Map<YarnLockEntry, NameVersion> identityByEntry) {
        identityOf(entry).ifPresent(identity -> {
            identityByEntry.put(entry, identity);
            for (YarnLockEntryId id : entry.getIds()) {
                identityByDescriptor.put(stripQualifiers(id.getRawDescriptor()), identity);
            }
        });
    }

    // Yarn 2+ entries have a "resolution:"; Yarn 1 entries do not, so only its alias entries use the "resolved" tarball URL
    private static Optional<NameVersion> identityOf(YarnLockEntry entry) {
        if (entry.getResolution() != null) {
            return parseRegistryIdentity(entry.getResolution(), entry.getVersion());
        }
        boolean alias = entry.getIds().stream().anyMatch(id -> isAliasDescriptor(id.getRawDescriptor()));
        return alias ? parseResolvedIdentity(entry.getResolved(), entry.getVersion()) : Optional.empty();
    }

    // "alias@npm:real@1.0.0", "alias@npm:real" or "@scope/alias@npm:@scope/real", with or without a range after the real name
    private static boolean isAliasDescriptor(String descriptor) {
        int marker = descriptor.indexOf(NPM_ALIAS_MARKER, 1);
        return marker > 0 && descriptor.length() > marker + NPM_ALIAS_MARKER.length();
    }

    public Optional<NameVersion> forEntry(YarnLockEntry entry) {
        return Optional.ofNullable(identityByEntry.get(entry));
    }

    /**
     * @return the real package for a dependency "name: range" from a package.json or an entry's dependencies block
     */
    public Optional<NameVersion> forDependency(String name, String range) {
        NameVersion identity = identityByDescriptor.get(stripQualifiers(name + "@" + range));
        if (identity == null && !range.contains(":")) {
            // package.json ranges lack the protocol yarn.lock adds ("^1.0.0" -> "npm:^1.0.0")
            identity = identityByDescriptor.get(name + "@" + NPM_PROTOCOL + range);
        }
        return Optional.ofNullable(identity);
    }

    /**
     * Real npm package of a "resolution:" value, e.g. "string-width@npm:4.2.3" or "ms-alias@patch:ms@npm%3A2.1.3#./x.patch"
     * (the patched package). Non-registry resolutions yield empty.
     */
    public static Optional<NameVersion> parseRegistryIdentity(@Nullable String resolution, @Nullable String entryVersion) {
        if (resolution == null || StringUtils.isBlank(entryVersion)) {
            return Optional.empty();
        }
        String locator = stripQualifiers(resolution.trim());
        int nameEnd = locator.indexOf('@', 1); // the name may be scoped ("@scope/pkg@npm:1.0.0")
        if (nameEnd < 0) {
            return Optional.empty();
        }
        String name = locator.substring(0, nameEnd);
        String protocolAndRest = locator.substring(nameEnd + 1);
        if (protocolAndRest.startsWith(NPM_PROTOCOL)) {
            return Optional.of(new NameVersion(name, entryVersion.trim()));
        }
        if (protocolAndRest.startsWith(PATCH_PROTOCOL)) {
            // the patched package is the locator before '#', percent-encoded: "ms@npm%3A2.1.3#./x.patch" -> "ms@npm:2.1.3"
            String patched = StringUtils.substringBefore(protocolAndRest.substring(PATCH_PROTOCOL.length()), "#");
            return percentDecode(patched).flatMap(decoded -> parseRegistryIdentity(decoded, entryVersion));
        }
        return Optional.empty();
    }

    // One level of decoding; a patch on a patch is encoded once more per level, so the recursion decodes the rest. '+' is literal here.
    private static Optional<String> percentDecode(String value) {
        try {
            return Optional.of(URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name()));
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return Optional.empty(); // malformed escape sequence
        }
    }

    /**
     * Real npm package of a Yarn 1 "resolved" tarball URL: the path before "/-/", keeping a "@scope/", whatever the registry prefix.
     * "https://registry.yarnpkg.com/@types/react-select/-/react-select-3.0.23.tgz#sha" is @types/react-select.
     */
    public static Optional<NameVersion> parseResolvedIdentity(@Nullable String resolved, @Nullable String entryVersion) {
        int tarball = resolved == null ? -1 : resolved.indexOf("/-/");
        if (tarball < 0 || StringUtils.isBlank(entryVersion)) {
            return Optional.empty();
        }
        String[] path = StringUtils.substringAfter(StringUtils.substringBefore(resolved, "/-/"), "://").split("/");
        if (path.length < 2) { // host only, no package name
            return Optional.empty();
        }
        String name = path[path.length - 1];
        if (path.length > 2 && path[path.length - 2].startsWith("@")) {
            name = path[path.length - 2] + "/" + name;
        }
        return Optional.of(new NameVersion(name, entryVersion.trim()));
    }

    // yarn.lock keys for patch:/file: carry "::version=...&hash=..." / "::locator=..." qualifiers that dependencies do not
    private static String stripQualifiers(String descriptor) {
        return StringUtils.substringBefore(descriptor, "::");
    }
}
