package com.musicupdater.app;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import java.io.*;

/** Test APK only. Never accepts a caller path, supplies generated tones only. */
public final class Fixtures extends ContentProvider {
  File tone;

  public boolean onCreate() {
    tone = new File(getContext().getCacheDir(), "tone.mp3");
    try (InputStream in = getContext().getAssets().open("one.mp3");
        OutputStream out = new FileOutputStream(tone)) {
      byte[] b = new byte[8192];
      for (int n; (n = in.read(b)) != -1; ) out.write(b, 0, n);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    return true;
  }

  public Cursor query(Uri uri, String[] fields, String where, String[] args, String order) {
    MatrixCursor c = new MatrixCursor(fields);
    String dir = DocumentsContract.getDocumentId(uri);
    boolean children = uri.getLastPathSegment().equals("children");
    int n = !children ? 1 : dir.equals("A") ? 3 : dir.equals("B") ? 5 : dir.equals("C") ? 10 : 100;
    for (int i = 0; i < n; i++) {
      String k = children ? dir + "/" + i + ".mp3" : dir;
      MatrixCursor.RowBuilder row = c.newRow();
      for (String f : fields)
        switch (f) {
          case "document_id":
            row.add(k);
            break;
          case "_display_name":
            row.add(k.replace('/', '-'));
            break;
          case "_size":
            row.add(tone.length());
            break;
          case "last_modified":
            row.add(tone.lastModified());
            break;
          case "mime_type":
            row.add(k.endsWith(".mp3") ? "audio/mpeg" : DocumentsContract.Document.MIME_TYPE_DIR);
            break;
          default:
            row.add(0);
        }
    }
    return c;
  }

  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    return ParcelFileDescriptor.open(tone, ParcelFileDescriptor.MODE_READ_ONLY);
  }

  public String getType(Uri uri) {
    return "audio/mpeg";
  }

  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String s, String[] a) {
    return 0;
  }

  public int update(Uri u, ContentValues v, String s, String[] a) {
    return 0;
  }
}
