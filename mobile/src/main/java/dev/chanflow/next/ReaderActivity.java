package dev.chanflow.next;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.WindowInsets;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class ReaderActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final Pattern API = Pattern.compile("/(?:boards|[a-z0-9]{1,12}/(?:catalog|archive|thread/[0-9]+))\\.json");
    private static final Pattern MEDIA = Pattern.compile("/[a-z0-9]{1,12}/[0-9]+s?\\.(?:jpg|jpeg|png|gif|webm|mp4)");
    private WebView reader;
    private long nextApiTime;

    @SuppressLint("SetJavaScriptEnabled")
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        reader = new WebView(this);
        if (Build.VERSION.SDK_INT >= 35) {
            reader.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        WebSettings settings = reader.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        reader.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (!req.getUrl().toString().startsWith(ORIGIN + "/") || !"GET".equals(req.getMethod())) {
                    return error(403);
                }
                String path = req.getUrl().getEncodedPath();
                if (path == null) return error(404);
                try {
                    if (path.equals("/")) path = "/index.html";
                    if (path.matches("/(?:index\\.html|ui\\.css|reader\\.js|store\\.js)")) {
                        String mime = path.endsWith(".html") ? "text/html" :
                                path.endsWith(".css") ? "text/css" : "text/javascript";
                        WebResourceResponse response = new WebResourceResponse(mime, "UTF-8",
                                getAssets().open(path.substring(1)));
                        Map<String,String> headers = new HashMap<>();
                        headers.put("Cache-Control", "no-store");
                        headers.put("Content-Security-Policy", "default-src 'self'; img-src 'self' blob:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'none'");
                        response.setResponseHeaders(headers);
                        return response;
                    }
                    if (req.isForMainFrame()) return error(403);
                    if (API.matcher(path).matches()) {
                        paceApi();
                        return remote("https://a.4cdn.org" + path, null);
                    }
                    if (MEDIA.matcher(path).matches()) {
                        return remote("https://i.4cdn.org" + path, req.getRequestHeaders().get("Range"));
                    }
                    return error(404);
                } catch (IOException failure) {
                    return error(502);
                }
            }
        });
        setContentView(reader);
        reader.loadUrl(ORIGIN + "/");
    }

    private synchronized void paceApi() {
        long wait = nextApiTime - SystemClock.elapsedRealtime();
        if (wait > 0) SystemClock.sleep(wait);
        nextApiTime = SystemClock.elapsedRealtime() + 1100;
    }

    private static WebResourceResponse remote(String address, String range) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(45000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "ChanFlowNext/1.0 Android");
        connection.setRequestProperty("Accept-Encoding", "identity");
        if (range != null && range.matches("bytes=\\d+-\\d*")) connection.setRequestProperty("Range", range);
        int code = connection.getResponseCode();
        if (code != 200 && code != 206) {
            connection.disconnect();
            return error(code == 404 ? 404 : 502);
        }
        Map<String,String> headers = new HashMap<>();
        for (String name : new String[]{"Content-Length","Content-Range","Accept-Ranges","Cache-Control"}) {
            String value = connection.getHeaderField(name);
            if (value != null) headers.put(name, value);
        }
        String type = connection.getContentType();
        String mime = type == null ? "application/octet-stream" : type.split(";")[0];
        InputStream stream = connection.getInputStream();
        return new WebResourceResponse(mime, address.endsWith(".json") ? "UTF-8" : null,
                code, code == 206 ? "Partial Content" : "OK", headers, stream);
    }

    private static WebResourceResponse error(int code) {
        return new WebResourceResponse("text/plain", "UTF-8", code, "Unavailable",
                new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }

    @Override public void onBackPressed() {
        reader.evaluateJavascript("window.readerBack?.() || false", value -> {
            if (!"true".equals(value)) moveTaskToBack(true);
        });
    }
    @Override protected void onPause() {
        reader.evaluateJavascript("document.querySelector('video')?.pause()", null);
        reader.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        reader.onResume();
    }
    @Override protected void onDestroy() {
        reader.destroy();
        super.onDestroy();
    }
}
