package com.github.tvbox.osc.player;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 央视网直播网页播放器：复用官方直播页自带的 CDRM 解密播放能力，
 * 通过注入脚本裁出视频区域、隐藏页面控件并锁定最高清晰度。
 */
public final class CctvWebPlayer {

    private static final String TAG = "CctvWeb";
    private static final String ASSET_NAME = "cctv_live.js";
    private static final long STATE_POLL_INTERVAL_MS = 1000L;
    private static final long STARTUP_POLL_INTERVAL_MS = 150L;
    private static final long REVEAL_TIMEOUT_MS = 5000L;
    private static final int MAX_REINJECT_ATTEMPTS = 8;
    private static final Pattern CHROME_VERSION_PATTERN = Pattern.compile("Chrome/(\\d+)");
    private static final String DESKTOP_USER_AGENT_TEMPLATE =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/%s.0.0.0 Safari/537.36";

    private static final String STATE_SCRIPT =
            "(function(){try{"
                    + "if(window.__tvboxState){return window.__tvboxState();}"
                    + "return null;"
                    + "}catch(e){return null;}})()";

    private static final String PAUSE_ALL_SCRIPT =
            "(function(){try{"
                    + "window.__tvboxUserPaused=true;"
                    + "if(window.__tvboxSetPaused){window.__tvboxSetPaused(true);return true;}"
                    + "var videos=document.querySelectorAll('video');"
                    + "for(var i=0;i<videos.length;i++){try{videos[i].pause();}catch(e){}}"
                    + "}catch(e){}return true;})()";

    private static final String RESUME_SCRIPT =
            "(function(){try{"
                    + "window.__tvboxUserPaused=false;"
                    + "if(window.__tvboxSetPaused){window.__tvboxSetPaused(false);return true;}"
                    + "var videos=document.querySelectorAll('video');"
                    + "for(var i=0;i<videos.length;i++){try{videos[i].play();}catch(e){}}"
                    + "}catch(e){}return true;})()";

    public interface Listener {
        void onPageError(String message);

        void onStateChanged(State state);
    }

    public static final class State {
        public String url = "";
        public boolean hasPlayer;
        public boolean hasVideo;
        public int readyState;
        public boolean paused = true;
        public int width;
        public int height;
        public boolean cropped;
        public boolean frameReady;
        public String notice = "";
        public String resolution = "";
        public String maxResolution = "";
        public boolean lockedMax;
        public int errorCode;
        public String lastError = "";
        public boolean userPaused;

        static State fromJson(JSONObject json) {
            State state = new State();
            state.url = json.optString("url", "");
            state.hasPlayer = json.optBoolean("hasPlayer", false);
            state.hasVideo = json.optBoolean("hasVideo", false);
            state.readyState = json.optInt("readyState", 0);
            state.paused = json.optBoolean("paused", true);
            state.width = json.optInt("width", 0);
            state.height = json.optInt("height", 0);
            state.cropped = json.optBoolean("cropped", false);
            state.frameReady = json.optBoolean("frameReady", false);
            state.notice = json.optString("notice", "");
            state.resolution = json.optString("resolution", "");
            state.maxResolution = json.optString("maxResolution", "");
            state.lockedMax = json.optBoolean("lockedMax", false);
            state.errorCode = json.optInt("errorCode", 0);
            state.lastError = json.optString("lastError", "");
            state.userPaused = json.optBoolean("userPaused", false);
            return state;
        }

        String signature() {
            return (hasPlayer ? 1 : 0) + "|" + (hasVideo ? 1 : 0) + "|" + readyState + "|"
                    + (paused ? 1 : 0) + "|" + width + "x" + height + "|" + resolution + "|"
                    + maxResolution + "|" + (lockedMax ? 1 : 0) + "|" + errorCode + "|" + lastError
                    + "|" + (cropped ? 1 : 0) + (frameReady ? 1 : 0);
        }
    }

    private final WebView webView;
    private final View coverView;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final String injectionScript;
    private final boolean debuggable;

    private Listener listener;
    private boolean active;
    private boolean pageReady;
    private boolean injected;
    private boolean revealed;
    private int reinjectAttempts;
    private int generation;
    private String lastSignature = "";

    public CctvWebPlayer(Activity activity, WebView webView, View coverView) {
        this.webView = webView;
        this.coverView = coverView;
        this.injectionScript = loadInjectionScript(activity);
        this.debuggable = (activity.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        configureWebView();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isActive() {
        return active;
    }

    public void play(String url) {
        active = true;
        pageReady = false;
        injected = false;
        revealed = false;
        reinjectAttempts = 0;
        generation++;
        lastSignature = "";
        mainHandler.removeCallbacks(tickRunnable);
        mainHandler.removeCallbacks(revealTimeoutRunnable);
        try {
            showCover();
            webView.onResume();
            webView.setVisibility(View.VISIBLE);
            webView.loadUrl(url);
        } catch (Exception e) {
            Log.w(TAG, "play failed", e);
            notifyPageError("网页播放器打开失败：" + e.getMessage());
        }
    }

    public void stop() {
        if (!active && webView.getVisibility() == View.GONE) {
            return;
        }
        active = false;
        pageReady = false;
        injected = false;
        revealed = false;
        generation++;
        mainHandler.removeCallbacks(tickRunnable);
        mainHandler.removeCallbacks(revealTimeoutRunnable);
        hideCover();
        webView.setVisibility(View.GONE);
        try {
            webView.evaluateJavascript(PAUSE_ALL_SCRIPT, null);
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.onPause();
        } catch (Exception e) {
            Log.w(TAG, "stop error", e);
        }
    }

    public void pauseForBackground() {
        if (!active) {
            return;
        }
        try {
            webView.evaluateJavascript(PAUSE_ALL_SCRIPT, null);
            webView.onPause();
        } catch (Exception e) {
            Log.w(TAG, "pause error", e);
        }
    }

    public void resumeFromBackground() {
        if (!active) {
            return;
        }
        try {
            webView.onResume();
            webView.evaluateJavascript(RESUME_SCRIPT, null);
        } catch (Exception e) {
            Log.w(TAG, "resume error", e);
        }
    }

    public void pausePlayback() {
        if (!active) {
            return;
        }
        try {
            webView.evaluateJavascript(PAUSE_ALL_SCRIPT, null);
        } catch (Exception e) {
            Log.w(TAG, "pause playback error", e);
        }
    }

    public void resumePlayback() {
        if (!active) {
            return;
        }
        try {
            webView.evaluateJavascript(RESUME_SCRIPT, null);
        } catch (Exception e) {
            Log.w(TAG, "resume playback error", e);
        }
    }

    public void destroy() {
        stop();
        mainHandler.removeCallbacksAndMessages(null);
        try {
            webView.removeAllViews();
            webView.destroy();
        } catch (Exception e) {
            Log.w(TAG, "destroy error", e);
        }
    }

    private void configureWebView() {
        WebView.setWebContentsDebuggingEnabled(debuggable);

        WebSettings settings = webView.getSettings();
        // 央视网移动版页面会把 CCTV-3/6/8 等频道跳转到央视频页面，
        // 这里固定使用桌面 UA 走官方 PC 直播页，和 PC 端实现保持一致。
        settings.setUserAgentString(buildDesktopUserAgent(settings.getUserAgentString()));
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(false);
        settings.setSupportZoom(false);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);

        webView.setBackgroundColor(Color.BLACK);
        webView.setFocusable(false);
        webView.setFocusableInTouchMode(false);
        webView.setLongClickable(false);
        webView.setHapticFeedbackEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setVerticalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setOnLongClickListener(v -> true);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new CctvWebViewClient());
        webView.setWebChromeClient(new CctvChromeClient());

        // 与 PC 端 AddScriptToExecuteOnDocumentCreated 对齐：在文档创建时立刻注入，
        // 首帧绘制前就禁用原生 controls、隐藏页面控件并接管 #player。
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(
                        webView, injectionScript, Collections.singleton("*"));
            } catch (Exception e) {
                Log.w(TAG, "document-start script failed", e);
            }
        }
    }

    private static String buildDesktopUserAgent(String currentUserAgent) {
        String majorVersion = "131";
        if (currentUserAgent != null) {
            Matcher matcher = CHROME_VERSION_PATTERN.matcher(currentUserAgent);
            if (matcher.find()) {
                majorVersion = matcher.group(1);
            }
        }
        return String.format(DESKTOP_USER_AGENT_TEMPLATE, majorVersion);
    }

    private String loadInjectionScript(Activity activity) {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                activity.getAssets().open(ASSET_NAME), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        } catch (Exception e) {
            Log.w(TAG, "load " + ASSET_NAME + " failed", e);
        }
        return builder.toString();
    }

    private void injectScript() {
        if (!active) {
            return;
        }
        injected = true;
        try {
            webView.evaluateJavascript(injectionScript, null);
        } catch (Exception e) {
            Log.w(TAG, "inject error", e);
        }
    }

    private void showCover() {
        if (coverView != null) {
            coverView.setVisibility(View.VISIBLE);
        }
    }

    private void hideCover() {
        if (coverView != null) {
            coverView.setVisibility(View.GONE);
        }
    }

    private void maybeReveal(State state) {
        if (!active || revealed || state == null) {
            return;
        }
        boolean frameVisible = state.hasVideo && state.frameReady
                && state.readyState >= 2 && state.width > 0 && state.height > 0;
        boolean noticeVisible = state.cropped && state.notice != null && !state.notice.isEmpty();
        if (frameVisible) {
            reveal();
        } else if (noticeVisible) {
            reveal();
        }
    }

    private void reveal() {
        if (revealed) {
            return;
        }
        revealed = true;
        mainHandler.removeCallbacks(revealTimeoutRunnable);
        hideCover();
    }

    private final Runnable revealTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || revealed || !pageReady) {
                return;
            }
            // 页面没有视频帧（例如官网版权/时段限制提示）时，超时后显示页面，
            // 让官网错误提示可见，同时仍保持页面裁剪后的黑色背景。
            reveal();
        }
    };

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || !pageReady) {
                return;
            }
            try {
                final int tickGeneration = generation;
                webView.evaluateJavascript(STATE_SCRIPT, raw -> {
                    if (tickGeneration == generation) {
                        handleStateRaw(raw);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "tick error", e);
            }
            mainHandler.postDelayed(this, revealed ? STATE_POLL_INTERVAL_MS : STARTUP_POLL_INTERVAL_MS);
        }
    };

    private void handleStateRaw(String raw) {
        if (!active) {
            return;
        }
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed) || "\"null\"".equals(trimmed)) {
            if (!injected || reinjectAttempts < MAX_REINJECT_ATTEMPTS) {
                reinjectAttempts++;
                injectScript();
            }
            return;
        }
        try {
            if (trimmed.startsWith("\"")) {
                JSONArray wrapper = new JSONArray("[" + trimmed + "]");
                trimmed = wrapper.optString(0, "");
            }
            if (trimmed.isEmpty()) {
                return;
            }
            State state = State.fromJson(new JSONObject(trimmed));
            maybeReveal(state);
            String signature = state.signature();
            if (!signature.equals(lastSignature)) {
                lastSignature = signature;
                if (listener != null) {
                    listener.onStateChanged(state);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "parse state failed", e);
        }
    }

    private void notifyPageError(String message) {
        Log.w(TAG, message);
        if (listener != null) {
            listener.onPageError(message);
        }
    }

    private boolean isAllowedNavigation(String url) {
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            String host = uri.getHost();
            return host != null && "tv.cctv.com".equalsIgnoreCase(host);
        } catch (Exception e) {
            return false;
        }
    }

    private final class CctvWebViewClient extends WebViewClient {

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            if (!active) {
                return;
            }
            generation++;
            pageReady = false;
            injected = false;
            reinjectAttempts = 0;
            lastSignature = "";
            mainHandler.removeCallbacks(tickRunnable);
            mainHandler.removeCallbacks(revealTimeoutRunnable);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            super.onPageCommitVisible(view, url);
            if (active && !injected) {
                injectScript();
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (!active) {
                return;
            }
            pageReady = true;
            injectScript();
            mainHandler.removeCallbacks(tickRunnable);
            mainHandler.postDelayed(tickRunnable, STARTUP_POLL_INTERVAL_MS);
            mainHandler.removeCallbacks(revealTimeoutRunnable);
            mainHandler.postDelayed(revealTimeoutRunnable, REVEAL_TIMEOUT_MS);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl() == null ? "" : request.getUrl().toString();
            return !isAllowedNavigation(url);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return !isAllowedNavigation(url);
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.proceed();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (!active || request == null || !request.isForMainFrame()) {
                return;
            }
            int code = error == null ? 0 : error.getErrorCode();
            if (code == -3) {
                // ERR_ABORTED：快速切换频道时旧页面被取消，属于正常情况。
                return;
            }
            String description = error == null || error.getDescription() == null
                    ? "未知错误" : error.getDescription().toString();
            notifyPageError("央视网频道加载失败：" + description);
        }
    }

    private final class CctvChromeClient extends WebChromeClient {

        @Override
        public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            // 页面视频保持内嵌裁切渲染，不使用系统全屏容器。
            if (callback != null) {
                callback.onCustomViewHidden();
            }
        }

        @Override
        public void onHideCustomView() {
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            if (request != null) {
                request.deny();
            }
        }
    }
}
