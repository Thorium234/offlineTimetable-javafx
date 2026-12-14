package com.thorium.ui.update;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GitHubUpdateService {

    private static final String OWNER = "Thorium234";
    private static final String REPO = "offlineTimetable-javafx";
    private static final String API_URL = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";

    private final HttpClient client = HttpClient.newHttpClient();

    public record ReleaseInfo(String tagName, String name, String body, String assetUrl, String assetName) {}

    public ReleaseInfo checkLatest() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(API_URL))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Thorium-Updater")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("GitHub API returned " + response.statusCode());
        }
        String json = response.body();
        String tag = findString(json, "tag_name");
        String name = findString(json, "name");
        String body = findString(json, "body");

        List<String> urls = findAll(json, "\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"");
        List<String> names = findAll(json, "\"name\"\\s*:\\s*\"([^\"]+)\"");
        String assetUrl = null;
        String assetName = null;
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            String n = i < names.size() ? names.get(i) : "";
            if (url.toLowerCase().endsWith(".exe")) {
                assetUrl = url;
                assetName = n.isEmpty() ? url.substring(url.lastIndexOf('/') + 1) : n;
                break;
            }
        }
        if (assetUrl == null && !urls.isEmpty()) {
            assetUrl = urls.get(0);
            assetName = urls.get(0).substring(urls.get(0).lastIndexOf('/') + 1);
        }
        return new ReleaseInfo(tag, name, body, assetUrl, assetName);
    }

    public Path download(String url, Path target, Consumer<Double> progress) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "Thorium-Updater")
                .GET()
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("Download returned " + response.statusCode());
        }
        long total = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
        try (InputStream in = response.body();
             var out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            long done = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                done += read;
                if (total > 0 && progress != null) {
                    progress.accept((double) done / (double) total);
                }
            }
        }
        return target;
    }

    public static boolean isNewer(String latest, String current) {
        String l = strip(latest);
        String c = strip(current);
        String[] la = l.split("\\.");
        String[] ca = c.split("\\.");
        int n = Math.max(la.length, ca.length);
        for (int i = 0; i < n; i++) {
            int lv = i < la.length ? parseInt(la[i]) : 0;
            int cv = i < ca.length ? parseInt(ca[i]) : 0;
            if (lv != cv) {
                return lv > cv;
            }
        }
        return false;
    }

    private static String strip(String v) {
        if (v == null) return "0";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int dash = s.indexOf('-');
        if (dash >= 0) {
            s = s.substring(0, dash);
        }
        return s;
    }

    private static int parseInt(String s) {
        StringBuilder digits = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (Character.isDigit(ch)) digits.append(ch);
            else break;
        }
        if (digits.length() == 0) return 0;
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String findString(String json, String key) {
        Pattern p = Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) {
            return unescape(m.group(1));
        }
        return null;
    }

    private static List<String> findAll(String json, String regex) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile(regex).matcher(json);
        while (m.find()) {
            out.add(unescape(m.group(1)));
        }
        return out;
    }

    private static String unescape(String s) {
        return s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
