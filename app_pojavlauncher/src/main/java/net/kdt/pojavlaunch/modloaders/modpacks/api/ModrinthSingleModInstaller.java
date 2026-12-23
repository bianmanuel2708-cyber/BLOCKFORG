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
import java.util.Set;

/** Installs a Modrinth project version and its required project dependencies into the active profile. */
public final class ModrinthSingleModInstaller {
    private static final ApiHandler API = new ApiHandler("https://api.modrinth.com/v2");

    private ModrinthSingleModInstaller() {}

    public static void install(ModDetail detail, int selectedVersion) throws IOException {
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        if (profile == null || profile.lastVersionId == null) throw new IOException("Select a Minecraft profile first.");
        String loader = detectLoader(profile.lastVersionId);
        if (loader == null) throw new IOException("Install Fabric, Forge, NeoForge or Quilt before installing mods.");

        File gameDir = Tools.getGameDirPath(profile);
        File modsDir = new File(gameDir, "mods");
        if (!modsDir.exists() && !modsDir.mkdirs()) throw new IOException("Could not create the mods folder.");

        String gameVersion = detail.mcVersionNames[selectedVersion];
        String versionId = detail.versionIds[selectedVersion];
        JsonObject version = API.get("version/" + versionId, JsonObject.class);
        if (version == null) throw new IOException("Could not load the selected Modrinth version.");
        if (!supports(version, gameVersion, loader)) throw new IOException("This mod version is not compatible with the selected Minecraft version and mod loader.");

        ModDownloader downloader = new ModDownloader(modsDir, true);
        Set<String> downloaded = new HashSet<>();
        submitVersionFiles(version, downloader, downloaded);

        JsonArray dependencies = version.getAsJsonArray("dependencies");
        if (dependencies != null) {
            for (int i = 0; i < dependencies.size(); i++) {
                JsonObject dependency = dependencies.get(i).getAsJsonObject();
                if (!"required".equals(string(dependency, "dependency_type"))) continue;
                String dependencyVersionId = string(dependency, "version_id");
                JsonObject dependencyVersion;
                if (dependencyVersionId != null) {
                    dependencyVersion = API.get("version/" + dependencyVersionId, JsonObject.class);
                } else {
                    String projectId = string(dependency, "project_id");
                    if (projectId == null) continue;
                    JsonArray candidates = API.get("project/" + projectId + "/version", JsonArray.class);
                    dependencyVersion = chooseVersion(candidates, gameVersion, loader);
                }
                if (dependencyVersion == null) throw new IOException("A required dependency is unavailable for " + gameVersion + " (" + loader + ").");
                submitVersionFiles(dependencyVersion, downloader, downloaded);
            }
        }
        downloader.awaitFinish(new DownloaderProgressWrapper(R.string.modpack_download_downloading_mods, ProgressLayout.INSTALL_MODPACK));
    }

    private static boolean supports(JsonObject version, String gameVersion, String loader) {\n        if (version == null) return false;\n        JsonArray games = version.getAsJsonArray("game_versions");\n        JsonArray loaders = version.getAsJsonArray("loaders");\n        boolean gameMatch = false, loaderMatch = false;\n        if (games != null) for (int j = 0; j < games.size(); j++) if (gameVersion.equals(games.get(j).getAsString())) gameMatch = true;\n        if (loaders != null) for (int j = 0; j < loaders.size(); j++) if (loader.equals(loaders.get(j).getAsString())) loaderMatch = true;\n        return gameMatch && loaderMatch;\n    }\n\n    private static JsonObject chooseVersion(JsonArray versions, String gameVersion, String loader) {
        if (versions == null) return null;
        for (int i = 0; i < versions.size(); i++) {
            JsonObject candidate = versions.get(i).getAsJsonObject();
            JsonArray games = candidate.getAsJsonArray("game_versions");
            JsonArray loaders = candidate.getAsJsonArray("loaders");
            boolean gameMatch = false, loaderMatch = false;
            if (games != null) for (int j = 0; j < games.size(); j++) if (gameVersion.equals(games.get(j).getAsString())) gameMatch = true;
            if (loaders != null) for (int j = 0; j < loaders.size(); j++) if (loader.equals(loaders.get(j).getAsString())) loaderMatch = true;
            if (gameMatch && loaderMatch) return candidate;
        }
        return null;
    }

    private static void submitVersionFiles(JsonObject version, ModDownloader downloader, Set<String> downloaded) throws IOException {
        JsonArray files = version.getAsJsonArray("files");
        if (files == null || files.size() == 0) throw new IOException("Modrinth version has no downloadable files.");
        JsonObject selected = files.get(0).getAsJsonObject();
        for (int i = 0; i < files.size(); i++) {
            JsonObject candidate = files.get(i).getAsJsonObject();
            if (candidate.has("primary") && candidate.get("primary").getAsBoolean()) { selected = candidate; break; }
        }
        String fileName = string(selected, "filename");
        String url = string(selected, "url");
        if (fileName == null || url == null || fileName.contains("/") || fileName.contains("\\\\")) throw new IOException("Invalid mod file metadata.");
        if (!downloaded.add(fileName)) return;
        String sha1 = null;
        if (selected.has("hashes") && selected.get("hashes").isJsonObject()) sha1 = string(selected.getAsJsonObject("hashes"), "sha1");
        int size = selected.has("size") ? selected.get("size").getAsInt() : 0;
        downloader.submitDownload(size, fileName, sha1, url);
    }

    private static String detectLoader(String versionId) {
        String id = versionId.toLowerCase(java.util.Locale.ROOT);
        if (id.contains("fabric")) return "fabric";
        if (id.contains("forge")) return "forge";
        if (id.contains("neoforge")) return "neoforge";
        if (id.contains("quilt")) return "quilt";
        return null;
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
