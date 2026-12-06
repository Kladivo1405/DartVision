package si.dartvision.skupina;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.util.Arrays;

public final class MainActivity extends Activity {
    private static final String SITE = "https://kladivo1405.github.io/DartVision/";
    private static final int CAMERA_PERMISSION = 70;
    private static final int PHOTO_CHOOSER = 71;
    private WebView web;
    private PermissionRequest pendingCamera;
    private ValueCallback<Uri[]> pendingPhoto;
    private String currentUrl = SITE;

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(13, 17, 15));
        getWindow().setNavigationBarColor(Color.rgb(13, 17, 15));
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(13, 17, 15));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (isAppUrl(url)) return false;
                if (request.isForMainFrame() && request.hasGesture() && "https".equals(url.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, url));
                    } catch (ActivityNotFoundException ignored) {
                        Toast.makeText(MainActivity.this, "Brskalnik ni na voljo.", Toast.LENGTH_SHORT).show();
                    }
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && isAppUrl(request.getUrl())) {
                    new android.app.AlertDialog.Builder(MainActivity.this)
                        .setMessage("Povezava z DartVision ni uspela. Preveri internetno povezavo.")
                        .setPositiveButton("Poskusi znova", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int button) { web.loadUrl(currentUrl); }
                        })
                        .setNegativeButton("Zapri", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int button) { finish(); }
                        })
                        .show();
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (!isAppOrigin(request.getOrigin()) ||
                        !Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) ||
                        pendingCamera != null) {
                    request.deny();
                    return;
                }
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    request.grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
                } else {
                    pendingCamera = request;
                    requestPermissions(new String[] { Manifest.permission.CAMERA }, CAMERA_PERMISSION);
                }
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (request == pendingCamera) pendingCamera = null;
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (!isAppUrl(Uri.parse(view.getUrl() == null ? "" : view.getUrl()))) return false;
                if (pendingPhoto != null) pendingPhoto.onReceiveValue(null);
                pendingPhoto = callback;
                try {
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    picker.addCategory(Intent.CATEGORY_OPENABLE);
                    picker.setType("image/*");
                    startActivityForResult(picker, PHOTO_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    pendingPhoto = null;
                    callback.onReceiveValue(null);
                }
                return true;
            }
        });
        setContentView(web);
        if (state == null || web.restoreState(state) == null) open(getIntent());
    }

    private static boolean isAppOrigin(Uri url) {
        return "https".equals(url.getScheme()) && "kladivo1405.github.io".equals(url.getHost()) &&
            (url.getPort() == -1 || url.getPort() == 443);
    }

    private static boolean isAppUrl(Uri url) {
        String path = url.getPath();
        return isAppOrigin(url) && path != null && path.startsWith("/DartVision/");
    }

    private void open(Intent intent) {
        Uri data = intent.getData();
        currentUrl = SITE;
        if (data != null && "dartvision".equals(data.getScheme()) && "skupina".equals(data.getHost()) &&
            data.getPathSegments().size() == 1) {
            String code = data.getPathSegments().get(0);
            if (code.matches("[a-f0-9]{32}")) currentUrl += "#skupina=" + code;
        }
        web.loadUrl(currentUrl);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getData() != null) open(intent);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != CAMERA_PERMISSION || pendingCamera == null) return;
        PermissionRequest request = pendingCamera;
        pendingCamera = null;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED &&
                web.getUrl() != null && isAppUrl(Uri.parse(web.getUrl()))) {
            request.grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        } else request.deny();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PHOTO_CHOOSER || pendingPhoto == null) return;
        ValueCallback<Uri[]> callback = pendingPhoto;
        pendingPhoto = null;
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        callback.onReceiveValue(uri != null && "content".equals(uri.getScheme()) ? new Uri[] {uri} : null);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        web.saveState(state);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (pendingCamera != null) pendingCamera.deny();
        if (pendingPhoto != null) pendingPhoto.onReceiveValue(null);
        web.destroy();
        super.onDestroy();
    }
}
