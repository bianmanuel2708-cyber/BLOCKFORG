package net.kdt.pojavlaunch.modloaders.modpacks.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.progresskeeper.DownloaderProgressWrapper;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Installs a Modrinth project version and its required dependencies into the active profile. */
public final class ModrinthSingleModInstaller {
    private static final ApiHandler API = new ApiHandler("https://api.modrinth.com/v2");

    private ModrinthSingleModInstaller() {}

    public static void install(ModDetail detail, int selectedVersion) throws IOException {
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        if (profile == null || profile.lastVersionId == null) throw new IOException("Select a Minecraft profile first.");
        String loader = detectLoader(profile.lastVersionId);
        if (loader == null) throw new IOException("Install Fabric, Forge, NeoForge or Quilt before installing mods.");

        String gameVersion = detail.mcVersionNames[selectedVersion];
        JsonObject version = API.get("version/" + detail.versionIds[selectedVersion], JsonObject.class);
        if (!supports(version, gameVersion, loader)) {
            throw new IOException("This mod version is not compatible with the selected Minecraft version and mod loader.");
        }

        File modsDir = new File(Tools.getGameDirPath(profile), "mods");
        if (!modsDir.exists() && !modsDir.mkdirs()) throw new IOException("Could not create the mods folder.");

        ModDownloader downloader = new ModDownloader(modsDir, true);
        Set<String> downloaded = new HashSet<>();
        submitVersionFiles(version, downloader, downloaded);

        JsonArray dependencies = version.getAsJsonArray("dependencies");
        if (dependencies != null) {
            for (int i = 0; i < dependencies.size(); i++) {
                JsonObject dependency = dependencies.get(i).getAsJsonObject();
                if (!"required".equals(string(dependency, "dependency_type"))) continue;
                String versionId = string(dependency, "version_id");
                JsonObject dependencyVersion;
                if (versionId != null) {
                    dependencyVersion = API.get("version/" + versionId, JsonObject.class);
                    if (!supports(dependencyVersion, gameVersion, loader)) {
                        throw new IOException("A required dependency is incompatible with the selected profile.");
                    }
                } else {
                    String projectId = string(dependency, "project_id");
                    if (projectId == null) throw new IOException("A required dependency is missing from Modrinth metadata.");
                    JsonArray candidates = API.get("project/" + projectId + "/version", JsonArray.class);
                    dependencyVersion = chooseVersion(candidates, gameVersion, loader);
                }
                if (dependencyVersion == null) {
                    throw new IOException("A required dependency is unavailable for " + gameVersion + " (" + loader + ").");
                }
                submitVersionFiles(dependencyVersion, downloader, downloaded);
            }
        }
        downloader.awaitFinish(new DownloaderProgressWrapper(R.string.modpack_download_downloading_mods, ProgressLayout.INSTALL_MODPACK));
    }

    /** Installs a conservative, loader-compatible performance set from Modrinth. */
    public static int installPerformancePack() throws IOException {
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        if (profile == null || profile.lastVersionId == null) throw new IOException("Select a Minecraft profile first.");
        String loader = detectLoader(profile.lastVersionId);
        if (loader == null) throw new IOException("Install Fabric, Forge, NeoForge or Quilt before installing performance mods.");

        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("1\\\\.\\\\d+(?:\\\\.\\\\d+)?").matcher(profile.lastVersionId);
        if (!matcher.find()) throw new IOException("Could not detect the Minecraft version in the selected profile.");
        String gameVersion = matcher.group();

        File modsDir = new File(Tools.getGameDirPath(profile), "mods");
        if (!modsDir.exists() && !modsDir.mkdirs()) throw new IOException("Could not create the mods folder.");
        ModDownloader downloader = new ModDownloader(modsDir, true);
        Set<String> downloaded = new HashSet<>();
        String[] projects = {"sodium", "lithium", "ferrite-core"};
        int selected = 0;
        for (String project : projects) {
            JsonArray versions = API.get("project/" + project + "/version", JsonArray.class);
            JsonObject compatible = chooseVersion(versions, gameVersion, loader);
            if (compatible == null) continue;
            int before = downloaded.size();
            submitVersionFiles(compatible, downloader, downloaded);
            if (downloaded.size() > before) selected++;
        }
        if (selected == 0) throw new IOException("No compatible performance mods were found for " + gameVersion + " (" + loader + ").");
        downloader.awaitFinish(new DownloaderProgressWrapper(R.string.modpack_download_downloading_mods, ProgressLayout.INSTALL_MODPACK));
        return selected;
    }

    private static boolean supports(JsonObject version, String gameVersion, String loader) {
        if (version == null) return false;
        JsonArray games = version.getAsJsonArray("game_versions");
        JsonArray loaders = version.getAsJsonArray("loaders");
        boolean gameMatch = false;
        boolean loaderMatch = false;
        if (games != null) {
            for (int i = 0; i < games.size(); i++) {
                if (gameVersion.equals(games.get(i).getAsString())) gameMatch = true;
            }
        }
        if (loaders != null) {
            for (int i = 0; i < loaders.size(); i++) {
                if (loader.equals(loaders.get(i).getAsString())) loaderMatch = true;
            }
        }
        return gameMatch && loaderMatch;
    }

    private static JsonObject chooseVersion(JsonArray versions, String gameVersion, String loader) {
        if (versions == null) return null;
        for (int i = 0; i < versions.size(); i++) {
            JsonObject candidate = versions.get(i).getAsJsonObject();
            if (supports(candidate, gameVersion, loader)) return candidate;
        }
        return null;
    }

    private static void submitVersionFiles(JsonObject version, ModDownloader downloader, Set<String> downloaded) throws IOException {
        JsonArray files = version.getAsJsonArray("files");
        if (files == null || files.size() == 0) throw new IOException("Modrinth version has no downloadable files.");
        JsonObject selected = files.get(0).getAsJsonObject();
        for (int i = 0; i < files.size(); i++) {
            JsonObject candidate = files.get(i).getAsJsonObject();
            if (candidate.has("primary") && candidate.get("primary").getAsBoolean()) {
                selected = candidate;
                break;
            }
        }
        String fileName = string(selected, "filename");
        String url = string(selected, "url");
        if (fileName == null || url == null || fileName.contains("/") || fileName.contains("\\\\") || !fileName.endsWith(".jar")) {
            throw new IOException("Invalid mod file metadata.");
        }
        if (!downloaded.add(fileName)) return;
        String sha1 = selected.has("hashes") && selected.get("hashes").isJsonObject()
                ? string(selected.getAsJsonObject("hashes"), "sha1") : null;
        int size = selected.has("size") ? selected.get("size").getAsInt() : 0;
        downloader.submitDownload(size, fileName, sha1, url);
    }

    private static String detectLoader(String versionId) {
        String id = versionId.toLowerCase(Locale.ROOT);
        if (id.contains("neoforge")) return "neoforge";
        if (id.contains("fabric")) return "fabric";
        if (id.contains("forge")) return "forge";
        if (id.contains("quilt")) return "quilt";
        return null;
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
