package com.abouayoub.publisher;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GitHubPublisher {
    private static final String API_BASE = "https://api.github.com";
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 60000;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static class PublishRequest {
        public String owner;
        public String repo;
        public String token;
        public String id;
        public String name;
        public String packageName;
        public String versionName;
        public int versionCode;
        public String size;
        public String category;
        public String description;
        public String tag;
        public File apkFile;
        public byte[] iconPngBytes;
    }

    public static class PublishedApp {
        public final String id;
        public final String name;
        public final String packageName;
        public final String versionName;
        public final int versionCode;
        public final String size;
        public final String category;
        public final String description;
        public final String iconUrl;
        public final String apkUrl;

        public PublishedApp(
                String id,
                String name,
                String packageName,
                String versionName,
                int versionCode,
                String size,
                String category,
                String description,
                String iconUrl,
                String apkUrl
        ) {
            this.id = id;
            this.name = name;
            this.packageName = packageName;
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.size = size;
            this.category = category;
            this.description = description;
            this.iconUrl = iconUrl;
            this.apkUrl = apkUrl;
        }

        public JSONObject toJson() throws Exception {
            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("name", name);
            obj.put("packageName", packageName);
            obj.put("versionName", versionName);
            obj.put("versionCode", versionCode);
            obj.put("size", size);
            obj.put("category", category);
            obj.put("description", description);
            obj.put("iconUrl", iconUrl);
            obj.put("apkUrl", apkUrl);
            return obj;
        }
    }

    public interface SimpleCallback {
        void onSuccess(String message);
        void onError(String error);
    }

    public interface PublishListener {
        void onStep(String message, int progressPercent);
        void onSuccess(String releaseUrl, String appName);
        void onError(String error);
    }

    public interface AppsListCallback {
        void onSuccess(List<PublishedApp> apps);
        void onError(String error);
    }

    public interface RawJsonCallback {
        void onSuccess(String jsonContent);
        void onError(String error);
    }

    public static void testConnection(String owner, String repo, String token, SimpleCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                HttpResponse resp = request("GET", API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo), token, null);
                if (resp.code != 200) {
                    throw new IOException(formatApiError(resp));
                }
                JSONObject obj = new JSONObject(resp.body);
                String defaultBranch = obj.optString("default_branch", "main");
                JSONObject perms = obj.optJSONObject("permissions");
                boolean canPush = perms != null && perms.optBoolean("push", false);
                if (!canPush) {
                    throw new IOException("الاتصال نجح لكن الرمز لا يملك صلاحية الكتابة (Contents: Read & Write أو repo).");
                }
                String msg = "تم الاتصال بنجاح بمستودع " + owner + "/" + repo + " (الفرع: " + defaultBranch + ")";
                MAIN_HANDLER.post(() -> callback.onSuccess(msg));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void publishApp(PublishRequest req, PublishListener listener) {
        EXECUTOR.execute(() -> {
            try {
                postStep(listener, "جاري التحقق من المستودع…", 5);
                String repoBase = API_BASE + "/repos/" + encPath(req.owner) + "/" + encPath(req.repo);
                HttpResponse repoResp = request("GET", repoBase, req.token, null);
                if (repoResp.code != 200) {
                    throw new IOException(formatApiError(repoResp));
                }
                JSONObject repoJson = new JSONObject(repoResp.body);
                String defaultBranch = repoJson.optString("default_branch", "main");

                // 1. Upload icon if available
                String iconPath = "icons/" + req.id + ".png";
                String iconUrl = "https://raw.githubusercontent.com/" + req.owner + "/" + req.repo + "/" + defaultBranch + "/" + iconPath;
                if (req.iconPngBytes != null && req.iconPngBytes.length > 0) {
                    postStep(listener, "1/3 جاري رفع أيقونة التطبيق…", 15);
                    String existingIconSha = getFileShaOrNull(repoBase + "/contents/" + iconPath + "?ref=" + encQuery(defaultBranch), req.token);
                    JSONObject iconBody = new JSONObject();
                    iconBody.put("message", "Upload icon for " + req.id);
                    iconBody.put("content", Base64.encodeToString(req.iconPngBytes, Base64.NO_WRAP));
                    iconBody.put("branch", defaultBranch);
                    if (existingIconSha != null) {
                        iconBody.put("sha", existingIconSha);
                    }
                    HttpResponse iconResp = request("PUT", repoBase + "/contents/" + iconPath, req.token, iconBody.toString());
                    if (iconResp.code != 200 && iconResp.code != 201) {
                        throw new IOException("فشل رفع الأيقونة: " + formatApiError(iconResp));
                    }
                }

                // 2. Get or create release and upload APK
                postStep(listener, "2/3 جاري تجهيز الإصدار " + req.tag + "…", 25);
                JSONObject releaseObj = getOrCreateRelease(repoBase, req);
                String uploadUrlTemplate = releaseObj.getString("upload_url");
                String uploadBase = uploadUrlTemplate.split("\\{")[0];
                String releaseHtmlUrl = releaseObj.optString("html_url", "https://github.com/" + req.owner + "/" + req.repo + "/releases");

                String safeVer = req.versionName.replaceAll("[^a-zA-Z0-9._-]", "_");
                String assetName = req.id + "_v" + safeVer + ".apk";

                // Delete existing asset with same name if re-uploading
                JSONArray assets = releaseObj.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.getJSONObject(i);
                        if (assetName.equals(asset.optString("name"))) {
                            long assetId = asset.getLong("id");
                            request("DELETE", repoBase + "/releases/assets/" + assetId, req.token, null);
                        }
                    }
                }

                String uploadEndpoint = uploadBase + "?name=" + encQuery(assetName);
                String downloadUrl = uploadReleaseAsset(uploadEndpoint, req.token, req.apkFile, progress -> {
                    int scaled = 25 + (int) (progress * 0.60);
                    postStep(listener, "2/3 جاري رفع ملف الـ APK… " + progress + "%", scaled);
                });

                // 3. Update apps.json
                postStep(listener, "3/3 جاري تحديث فهرس apps.json…", 90);
                String appsJsonUrl = repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch);
                HttpResponse catalogResp = request("GET", appsJsonUrl, req.token, null);
                String catalogSha = null;
                JSONArray catalogArray = new JSONArray();

                if (catalogResp.code == 200) {
                    JSONObject catalogFileObj = new JSONObject(catalogResp.body);
                    catalogSha = catalogFileObj.getString("sha");
                    String b64 = catalogFileObj.getString("content");
                    String decoded = new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
                    if (!decoded.trim().isEmpty()) {
                        catalogArray = new JSONArray(decoded);
                    }
                } else if (catalogResp.code != 404) {
                    throw new IOException("فشل قراءة apps.json: " + formatApiError(catalogResp));
                }

                JSONObject newEntry = new JSONObject();
                newEntry.put("id", req.id);
                newEntry.put("name", req.name);
                newEntry.put("packageName", req.packageName);
                newEntry.put("versionName", req.versionName);
                newEntry.put("versionCode", req.versionCode);
                newEntry.put("size", req.size);
                newEntry.put("category", req.category);
                newEntry.put("description", req.description);
                newEntry.put("iconUrl", iconUrl);
                newEntry.put("apkUrl", downloadUrl);

                boolean replaced = false;
                for (int i = 0; i < catalogArray.length(); i++) {
                    JSONObject item = catalogArray.getJSONObject(i);
                    if (req.id.equals(item.optString("id")) || req.packageName.equals(item.optString("packageName"))) {
                        catalogArray.put(i, newEntry);
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) {
                    catalogArray.put(newEntry);
                }

                String updatedJson = catalogArray.toString(2) + "\n";
                JSONObject putCatalog = new JSONObject();
                putCatalog.put("message", (replaced ? "Update " : "Add ") + req.id + " v" + req.versionName + " in apps.json");
                putCatalog.put("content", Base64.encodeToString(updatedJson.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                putCatalog.put("branch", defaultBranch);
                if (catalogSha != null) {
                    putCatalog.put("sha", catalogSha);
                }
                HttpResponse putResp = request("PUT", repoBase + "/contents/apps.json", req.token, putCatalog.toString());
                if (putResp.code != 200 && putResp.code != 201) {
                    throw new IOException("فشل تحديث apps.json: " + formatApiError(putResp));
                }

                postStep(listener, "تم النشر بنجاح!", 100);
                MAIN_HANDLER.post(() -> listener.onSuccess(releaseHtmlUrl, req.name));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> listener.onError(msg));
            }
        });
    }

    public static void fetchPublishedApps(String owner, String repo, String token, AppsListCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);
                HttpResponse resp = request("GET", repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token, null);
                if (resp.code == 404) {
                    MAIN_HANDLER.post(() -> callback.onSuccess(new ArrayList<>()));
                    return;
                }
                if (resp.code != 200) {
                    throw new IOException(formatApiError(resp));
                }
                JSONObject fileObj = new JSONObject(resp.body);
                String decoded = new String(Base64.decode(fileObj.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                JSONArray array = new JSONArray(decoded);
                List<PublishedApp> result = new ArrayList<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    result.add(new PublishedApp(
                            o.optString("id"),
                            o.optString("name"),
                            o.optString("packageName"),
                            o.optString("versionName"),
                            o.optInt("versionCode", 1),
                            o.optString("size"),
                            o.optString("category"),
                            o.optString("description"),
                            o.optString("iconUrl"),
                            o.optString("apkUrl")
                    ));
                }
                MAIN_HANDLER.post(() -> callback.onSuccess(result));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void saveAppInCatalog(
            String owner,
            String repo,
            String token,
            PublishedApp app,
            String originalId,
            SimpleCallback callback
    ) {
        EXECUTOR.execute(() -> {
            try {
                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);
                HttpResponse resp = request("GET", repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token, null);
                String sha = null;
                JSONArray array = new JSONArray();
                if (resp.code == 200) {
                    JSONObject fileObj = new JSONObject(resp.body);
                    sha = fileObj.getString("sha");
                    String decoded = new String(Base64.decode(fileObj.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                    if (!decoded.trim().isEmpty()) {
                        array = new JSONArray(decoded);
                    }
                } else if (resp.code != 404) {
                    throw new IOException(formatApiError(resp));
                }

                JSONObject newObj = app.toJson();
                boolean replaced = false;
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    String itemId = o.optString("id");
                    if ((originalId != null && !originalId.isEmpty() && originalId.equals(itemId))
                            || app.id.equals(itemId)) {
                        array.put(i, newObj);
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) {
                    array.put(newObj);
                }

                JSONObject body = new JSONObject();
                body.put("message", (replaced ? "Update " : "Add ") + app.id + " in apps.json");
                body.put("content", Base64.encodeToString((array.toString(2) + "\n").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                body.put("branch", defaultBranch);
                if (sha != null) {
                    body.put("sha", sha);
                }

                HttpResponse putResp = request("PUT", repoBase + "/contents/apps.json", token, body.toString());
                if (putResp.code != 200 && putResp.code != 201) {
                    throw new IOException(formatApiError(putResp));
                }
                String msg = replaced ? "تم تحديث بيانات التطبيق في apps.json" : "تمت إضافة التطبيق إلى apps.json";
                MAIN_HANDLER.post(() -> callback.onSuccess(msg));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void fetchRawCatalogJson(String owner, String repo, String token, RawJsonCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);
                HttpResponse resp = request("GET", repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token, null);
                if (resp.code == 404) {
                    MAIN_HANDLER.post(() -> callback.onSuccess("[]\n"));
                    return;
                }
                if (resp.code != 200) {
                    throw new IOException(formatApiError(resp));
                }
                JSONObject fileObj = new JSONObject(resp.body);
                String decoded = new String(Base64.decode(fileObj.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                MAIN_HANDLER.post(() -> callback.onSuccess(decoded));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void saveRawCatalogJson(String owner, String repo, String token, String jsonText, SimpleCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                JSONArray validated = new JSONArray(jsonText.trim());
                String pretty = validated.toString(2) + "\n";

                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);
                String sha = getFileShaOrNull(repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token);

                JSONObject body = new JSONObject();
                body.put("message", "Update apps.json from publisher app");
                body.put("content", Base64.encodeToString(pretty.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                body.put("branch", defaultBranch);
                if (sha != null) {
                    body.put("sha", sha);
                }

                HttpResponse putResp = request("PUT", repoBase + "/contents/apps.json", token, body.toString());
                if (putResp.code != 200 && putResp.code != 201) {
                    throw new IOException(formatApiError(putResp));
                }
                MAIN_HANDLER.post(() -> callback.onSuccess("تم حفظ وتحديث ملف apps.json على GitHub بنجاح"));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError("خطأ في الحفظ أو تنسيق JSON: " + msg));
            }
        });
    }

    public static void syncReleasesToCatalog(String owner, String repo, String token, SimpleCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);

                HttpResponse catalogResp = request("GET", repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token, null);
                String sha = null;
                JSONArray array = new JSONArray();
                if (catalogResp.code == 200) {
                    JSONObject fileObj = new JSONObject(catalogResp.body);
                    sha = fileObj.getString("sha");
                    String decoded = new String(Base64.decode(fileObj.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                    if (!decoded.trim().isEmpty()) {
                        array = new JSONArray(decoded);
                    }
                } else if (catalogResp.code != 404) {
                    throw new IOException(formatApiError(catalogResp));
                }

                java.util.Set<String> knownUrls = new java.util.HashSet<>();
                boolean hasStoreEntry = false;
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    String url = o.optString("apkUrl", "").trim();
                    if (!url.isEmpty()) {
                        knownUrls.add(url);
                    }
                    if ("abouayoub_store".equals(o.optString("id"))) {
                        hasStoreEntry = true;
                    }
                }

                HttpResponse relResp = request("GET", repoBase + "/releases", token, null);
                if (relResp.code != 200) {
                    throw new IOException(formatApiError(relResp));
                }
                JSONArray releases = new JSONArray(relResp.body);
                int added = 0;
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject rel = releases.getJSONObject(i);
                    if (rel.optBoolean("draft", false)) {
                        continue;
                    }
                    String tag = rel.optString("tag_name", "release_" + i);
                    if (hasStoreEntry && tag.toLowerCase(java.util.Locale.US).startsWith("store-")) {
                        continue;
                    }
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets == null) {
                        continue;
                    }
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject asset = assets.getJSONObject(j);
                        String assetName = asset.optString("name", "");
                        if (!assetName.toLowerCase(java.util.Locale.US).endsWith(".apk")) {
                            continue;
                        }
                        String downloadUrl = asset.optString("browser_download_url", "").trim();
                        if (downloadUrl.isEmpty() || knownUrls.contains(downloadUrl)) {
                            break;
                        }
                        String title = rel.optString("name", "").trim();
                        if (title.isEmpty()) {
                            title = tag;
                        }
                        String bodyText = rel.optString("body", "").trim();
                        if (bodyText.isEmpty()) {
                            bodyText = "تمت إضافته تلقائياً من إصدارات GitHub.";
                        }
                        long sizeBytes = asset.optLong("size", 0);
                        String id = ApkReader.sanitizeId(tag);
                        JSONObject entry = new JSONObject();
                        entry.put("id", id);
                        entry.put("name", title);
                        entry.put("packageName", "");
                        entry.put("versionName", tag);
                        entry.put("versionCode", 1);
                        entry.put("size", ApkReader.formatSize(sizeBytes));
                        entry.put("category", "إصدار مباشر");
                        entry.put("description", bodyText);
                        entry.put("iconUrl", "https://raw.githubusercontent.com/" + owner + "/" + repo + "/" + defaultBranch + "/icons/store.png");
                        entry.put("apkUrl", downloadUrl);
                        array.put(entry);
                        knownUrls.add(downloadUrl);
                        added++;
                        break;
                    }
                }

                if (added == 0) {
                    MAIN_HANDLER.post(() -> callback.onSuccess("ملف apps.json محدّث بالفعل — لا توجد إصدارات جديدة غير مضافة."));
                    return;
                }

                JSONObject putBody = new JSONObject();
                putBody.put("message", "Sync " + added + " release(s) into apps.json");
                putBody.put("content", Base64.encodeToString((array.toString(2) + "\n").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                putBody.put("branch", defaultBranch);
                if (sha != null) {
                    putBody.put("sha", sha);
                }
                HttpResponse putResp = request("PUT", repoBase + "/contents/apps.json", token, putBody.toString());
                if (putResp.code != 200 && putResp.code != 201) {
                    throw new IOException(formatApiError(putResp));
                }
                int count = added;
                MAIN_HANDLER.post(() -> callback.onSuccess("تمت إضافة " + count + " تطبيق/إصدار إلى apps.json بنجاح."));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void deleteAppFromCatalog(String owner, String repo, String token, String appId, SimpleCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                String repoBase = API_BASE + "/repos/" + encPath(owner) + "/" + encPath(repo);
                String defaultBranch = getDefaultBranch(repoBase, token);
                HttpResponse resp = request("GET", repoBase + "/contents/apps.json?ref=" + encQuery(defaultBranch), token, null);
                if (resp.code != 200) {
                    throw new IOException(formatApiError(resp));
                }
                JSONObject fileObj = new JSONObject(resp.body);
                String sha = fileObj.getString("sha");
                String decoded = new String(Base64.decode(fileObj.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                JSONArray array = new JSONArray(decoded);
                JSONArray updated = new JSONArray();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    if (!appId.equals(o.optString("id"))) {
                        updated.put(o);
                    }
                }
                JSONObject body = new JSONObject();
                body.put("message", "Remove " + appId + " from apps.json");
                body.put("content", Base64.encodeToString((updated.toString(2) + "\n").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                body.put("sha", sha);
                body.put("branch", defaultBranch);

                HttpResponse putResp = request("PUT", repoBase + "/contents/apps.json", token, body.toString());
                if (putResp.code != 200 && putResp.code != 201) {
                    throw new IOException(formatApiError(putResp));
                }
                MAIN_HANDLER.post(() -> callback.onSuccess("تم حذف التطبيق من فهرس المتجر"));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    private static String getDefaultBranch(String repoBase, String token) throws Exception {
        HttpResponse repoResp = request("GET", repoBase, token, null);
        if (repoResp.code != 200) {
            throw new IOException(formatApiError(repoResp));
        }
        return new JSONObject(repoResp.body).optString("default_branch", "main");
    }

    private static JSONObject getOrCreateRelease(String repoBase, PublishRequest req) throws Exception {
        HttpResponse existing = request("GET", repoBase + "/releases/tags/" + encQuery(req.tag), req.token, null);
        if (existing.code == 200) {
            return new JSONObject(existing.body);
        }
        if (existing.code != 404) {
            throw new IOException("فشل فحص الإصدار: " + formatApiError(existing));
        }
        JSONObject createBody = new JSONObject();
        createBody.put("tag_name", req.tag);
        createBody.put("name", req.name + " - الإصدار " + req.versionName);
        createBody.put("body", req.description == null ? "" : req.description);
        createBody.put("draft", false);
        createBody.put("prerelease", false);

        HttpResponse created = request("POST", repoBase + "/releases", req.token, createBody.toString());
        if (created.code != 201 && created.code != 200) {
            throw new IOException("فشل إنشاء الإصدار: " + formatApiError(created));
        }
        return new JSONObject(created.body);
    }

    private static String getFileShaOrNull(String url, String token) throws Exception {
        HttpResponse resp = request("GET", url, token, null);
        if (resp.code == 200) {
            return new JSONObject(resp.body).optString("sha", null);
        }
        return null;
    }

    private interface ProgressCallback {
        void onProgress(int percent);
    }

    private static String uploadReleaseAsset(String endpoint, String token, File file, ProgressCallback cb) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            long total = file.length();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(120000);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(total);
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            conn.setRequestProperty("User-Agent", "AbouAyoubPublisher/1.0");
            conn.setRequestProperty("Content-Type", "application/vnd.android.package-archive");

            long sent = 0;
            int lastPercent = -1;
            try (InputStream fis = new BufferedInputStream(new FileInputStream(file));
                 OutputStream os = conn.getOutputStream()) {
                byte[] buf = new byte[32 * 1024];
                int read;
                while ((read = fis.read(buf)) != -1) {
                    os.write(buf, 0, read);
                    sent += read;
                    if (total > 0) {
                        int p = (int) Math.min(100, (sent * 100L) / total);
                        if (p != lastPercent) {
                            lastPercent = p;
                            cb.onProgress(p);
                        }
                    }
                }
                os.flush();
            }

            HttpResponse resp = readResponse(conn);
            if (resp.code != 200 && resp.code != 201) {
                throw new IOException("فشل رفع ملف APK: " + formatApiError(resp));
            }
            JSONObject obj = new JSONObject(resp.body);
            return obj.getString("browser_download_url");
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResponse request(String method, String urlStr, String token, String jsonBody) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            conn.setRequestProperty("User-Agent", "AbouAyoubPublisher/1.0");

            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                    os.flush();
                }
            }
            return readResponse(conn);
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResponse readResponse(HttpURLConnection conn) throws IOException {
        int code = conn.getResponseCode();
        InputStream stream = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
        }
        return new HttpResponse(code, sb.toString());
    }

    private static String formatApiError(HttpResponse resp) {
        try {
            JSONObject obj = new JSONObject(resp.body);
            String msg = obj.optString("message", "");
            if (!msg.isEmpty()) {
                return "HTTP " + resp.code + " - " + msg;
            }
        } catch (Exception ignored) { }
        return "HTTP " + resp.code;
    }

    private static String encPath(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static String encQuery(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static void postStep(PublishListener listener, String msg, int progress) {
        MAIN_HANDLER.post(() -> listener.onStep(msg, progress));
    }

    private static class HttpResponse {
        final int code;
        final String body;

        HttpResponse(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }
}
