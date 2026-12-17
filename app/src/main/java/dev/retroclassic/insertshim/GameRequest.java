package dev.retroclassic.insertshim;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;

/**
 * Reads whatever Cocoon sent. The custom-player editor can send the game as a
 * path, a content URI, or a named extra, so every form is accepted.
 */
final class GameRequest {
    static final String EXTRA_PLATFORM = "PLATFORM";
    static final String EXTRA_TARGET = "TARGET";
    static final String EXTRA_ART = "ART";
    static final String EXTRA_TITLE = "TITLE";
    static final String EXTRA_PREVIEW = "PREVIEW";

    private static final String[] GAME_KEYS = {"ROM", "rom", "bootPath", "GAME", "game", "path", "file", "FILE"};
    private static final String EXTERNAL_DOCS = "com.android.externalstorage.documents";

    String path;        // absolute file path, if known
    Uri uri;            // content URI exactly as received, if any
    String platform;    // canonical system id
    ShimLogic.Target target;
    String title;
    String artPath;
    boolean preview;

    static GameRequest from(Context context, Intent intent) {
        GameRequest r = new GameRequest();
        Bundle ex = intent.getExtras();
        r.preview = intent.getBooleanExtra(EXTRA_PREVIEW, false);

        if (ex != null) {
            for (String key : GAME_KEYS) {
                if (ex.containsKey(key)) r.consider(context, ex.get(key));
            }
            for (String key : ex.keySet()) {
                if (key.equals(EXTRA_PLATFORM) || key.equals(EXTRA_TARGET) || key.equals(EXTRA_ART)
                        || key.equals(EXTRA_TITLE) || key.equals(EXTRA_PREVIEW)) continue;
                r.consider(context, ex.get(key));
            }
        }
        r.consider(context, intent.getData());
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) r.consider(context, clip.getItemAt(i).getUri());
        }

        String requested = intent.getStringExtra(EXTRA_PLATFORM);
        r.platform = ShimLogic.canonicalPlatform(requested);
        if (r.platform == null) r.platform = ShimLogic.inferPlatform(r.path);
        if (r.platform == null && r.uri != null) r.platform = ShimLogic.inferPlatform(r.uri.getLastPathSegment());

        r.target = ShimLogic.parseTarget(intent.getStringExtra(EXTRA_TARGET));
        if (r.target == null) r.target = ShimLogic.defaultTarget(r.platform);

        r.title = intent.getStringExtra(EXTRA_TITLE);
        if (r.title == null || r.title.trim().isEmpty()) {
            String source = r.path != null ? r.path : (r.uri != null ? r.uri.getLastPathSegment() : null);
            r.title = source != null ? ShimLogic.titleFromPath(source) : "";
        }
        r.artPath = intent.getStringExtra(EXTRA_ART);
        return r;
    }

    boolean hasGame() {
        return path != null || uri != null;
    }

    private void consider(Context context, Object value) {
        if (value == null) return;
        if (value instanceof Uri) {
            considerUri(context, (Uri) value);
        } else if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.startsWith("/")) {
                if (path == null) path = s;
            } else if (s.startsWith("content://") || s.startsWith("file://")) {
                considerUri(context, Uri.parse(s));
            }
        }
    }

    private void considerUri(Context context, Uri u) {
        String scheme = u.getScheme();
        if ("file".equals(scheme)) {
            if (path == null) path = u.getPath();
        } else if ("content".equals(scheme)) {
            if (uri == null) uri = u;
            if (path == null) path = pathFromContentUri(context, u);
        }
    }

    static String pathFromContentUri(Context context, Uri u) {
        try {
            if (EXTERNAL_DOCS.equals(u.getAuthority())) {
                String docId;
                if (DocumentsContract.isDocumentUri(context, u)) {
                    docId = DocumentsContract.getDocumentId(u);
                } else if (DocumentsContract.isTreeUri(u)) {
                    docId = DocumentsContract.getTreeDocumentId(u);
                } else {
                    docId = null;
                }
                String p = ShimLogic.documentIdToPath(docId);
                if (p != null) return p;
            }
        } catch (RuntimeException ignored) {
            // fall through to the _data column
        }
        Cursor c = null;
        try {
            c = context.getContentResolver().query(u, new String[]{"_data"}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex("_data");
                if (idx >= 0) {
                    String p = c.getString(idx);
                    if (p != null && p.startsWith("/")) return p;
                }
            }
        } catch (RuntimeException ignored) {
            // provider doesn't expose paths
        } finally {
            if (c != null) c.close();
        }
        return null;
    }
}
