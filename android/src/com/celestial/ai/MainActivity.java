package com.celestial.ai;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.webkit.JavascriptInterface;
import android.widget.Toast;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    private static final String HOST = "bugh4tti.github.io";
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private TextToSpeech voice;
    private boolean voiceReady;
    private final ArrayList<String> waiting = new ArrayList<>();
    private String pendingFile;
    private Uri shot;

    // Funciones que la pagina no puede hacer sola dentro de la app
    public class Bridge {
        @JavascriptInterface
        public void copy(final String text) {
            runOnUiThread(() -> ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("Celestial AI", text)));
        }

        @JavascriptInterface
        public void save(final String name, final String text) {
            runOnUiThread(() -> {
                pendingFile = text;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/markdown");
                i.putExtra(Intent.EXTRA_TITLE, name);
                open(i, 2);
            });
        }

        @JavascriptInterface
        public void speak(final String text) {
            runOnUiThread(() -> say(text));
        }

        @JavascriptInterface
        public void stop() {
            runOnUiThread(() -> {
                waiting.clear();
                if (voice != null) voice.stop();
            });
        }

        @JavascriptInterface
        public void share(final String text) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Compartir chat"));
            });
        }

        @JavascriptInterface
        public void print(final String title) {
            runOnUiThread(() -> ((PrintManager) getSystemService(Context.PRINT_SERVICE))
                    .print(title, web.createPrintDocumentAdapter(title), new PrintAttributes.Builder().build()));
        }

        @JavascriptInterface
        public void listen() {
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR");
                open(i, 3);
            });
        }
    }

    private void open(Intent i, int code) {
        try {
            startActivityForResult(i, code);
        } catch (android.content.ActivityNotFoundException e) {
            toast("Tu celular no tiene una app para esto");
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void say(String text) {
        if (voice != null && voiceReady) {
            voice.speak(text, TextToSpeech.QUEUE_ADD, null, "celestial");
            return;
        }
        waiting.add(text);
        if (voice != null) return;
        voice = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) {
                toast("No hay voz disponible en tu celular");
                waiting.clear();
                voice = null;
                return;
            }
            voiceReady = true;
            voice.setLanguage(new Locale("es", "AR"));
            for (String part : waiting) voice.speak(part, TextToSpeech.QUEUE_ADD, null, "celestial");
            waiting.clear();
        });
    }

    @Override
    protected void onDestroy() {
        if (voice != null) voice.shutdown();
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(0xFF061629);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                shot = null;
                Intent intent = params.createIntent();
                if (params.isCaptureEnabled()) {
                    String[] types = params.getAcceptTypes();
                    if (types.length > 0 && types[0].startsWith("video")) {
                        intent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
                        intent.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 0);
                        intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 30);
                    } else if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Images.Media.DISPLAY_NAME, "celestial-" + System.currentTimeMillis() + ".jpg");
                        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        shot = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                        intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                        intent.putExtra(MediaStore.EXTRA_OUTPUT, shot);
                        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    }
                }
                try {
                    startActivityForResult(intent, 1);
                } catch (android.content.ActivityNotFoundException e) {
                    picker = null;
                    return false;
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                Uri uri = Uri.parse(url);
                if (HOST.equals(uri.getHost())) return false;
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
                return true;
            }
        });
        // Los enlaces con target=_blank cargan aqui y pasan por shouldOverrideUrlLoading
        s.setSupportMultipleWindows(false);
        setContentView(web);
        web.loadUrl("https://" + HOST + "/Celestial-AI/");
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 2) {
            if (result == RESULT_OK && data != null && pendingFile != null) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    out.write(pendingFile.getBytes("UTF-8"));
                    toast("Archivo guardado");
                } catch (Exception e) {
                    toast("No se pudo guardar el archivo");
                }
            }
            pendingFile = null;
            return;
        }
        if (request == 3) {
            if (result != RESULT_OK || data == null) return;
            ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (heard != null && !heard.isEmpty()) {
                web.evaluateJavascript("window.onDictado(" + org.json.JSONObject.quote(heard.get(0)) + ")", null);
            }
            return;
        }
        if (request != 1 || picker == null) return;
        if (shot != null) {
            if (result == RESULT_OK) {
                picker.onReceiveValue(new Uri[] {shot});
            } else {
                getContentResolver().delete(shot, null, null);
                picker.onReceiveValue(null);
            }
            shot = null;
        } else {
            picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
        }
        picker = null;
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
