package com.musicupdater.app;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import java.io.FileNotFoundException;

/** Read-only projection of MediaStore fields for upstream DocumentFile. No exported grants. */
public final class MediaDocument extends ContentProvider {
  private static final String AUTHORITY = "org.musicclean.local.media";

  // DocumentFile asks only for explicit SAF grants. For our own read-only
  // projection check actual descriptor access on the underlying MediaStore URI.
  static Context forStorage(Context base) {
    return new ContextWrapper(base) {
      @Override
      public int checkCallingOrSelfUriPermission(Uri uri, int mode) {
        if (AUTHORITY.equals(uri.getAuthority()) && mode == Intent.FLAG_GRANT_READ_URI_PERMISSION) {
          try (ParcelFileDescriptor fd =
              base.getContentResolver().openFileDescriptor(source(uri), "r")) {
            if (fd != null) return android.content.pm.PackageManager.PERMISSION_GRANTED;
          } catch (Exception unavailable) {
          }
          return android.content.pm.PackageManager.PERMISSION_DENIED;
        }
        return super.checkCallingOrSelfUriPermission(uri, mode);
      }
    };
  }

  static String wrap(String value) {
    Uri u = Uri.parse(value);
    if (!"media".equals(u.getAuthority())) return value;
    return new Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath(value)
        .build()
        .toString();
  }

  static String unwrap(String value) {
    Uri u = Uri.parse(value);
    return AUTHORITY.equals(u.getAuthority()) ? source(u).toString() : value;
  }

  private static Uri source(Uri u) {
    Uri src = Uri.parse(u.getLastPathSegment());
    if (!"content".equals(src.getScheme()) || !"media".equals(src.getAuthority()))
      throw new SecurityException();
    return src;
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public String getType(Uri u) {
    return getContext().getContentResolver().getType(source(u));
  }

  @Override
  public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new SecurityException();
    return getContext().getContentResolver().openFileDescriptor(source(u), "r");
  }

  @Override
  public Cursor query(Uri u, String[] projection, String selection, String[] args, String order) {
    String[] cols =
        projection == null
            ? new String[] {
              Document.COLUMN_DOCUMENT_ID,
              Document.COLUMN_DISPLAY_NAME,
              Document.COLUMN_MIME_TYPE,
              Document.COLUMN_SIZE,
              Document.COLUMN_LAST_MODIFIED,
              Document.COLUMN_FLAGS
            }
            : projection;
    MatrixCursor result = new MatrixCursor(cols);
    try (Cursor c =
        getContext()
            .getContentResolver()
            .query(
                source(u),
                new String[] {"_id", "_display_name", "mime_type", "_size", "date_modified"},
                null,
                null,
                null)) {
      if (c != null && c.moveToFirst()) {
        MatrixCursor.RowBuilder row = result.newRow();
        for (String col : cols) {
          switch (col) {
            case Document.COLUMN_DOCUMENT_ID:
              row.add(c.getString(0));
              break;
            case Document.COLUMN_DISPLAY_NAME:
              row.add(c.getString(1));
              break;
            case Document.COLUMN_MIME_TYPE:
              row.add(c.getString(2));
              break;
            case Document.COLUMN_SIZE:
              row.add(c.getLong(3));
              break;
            case Document.COLUMN_LAST_MODIFIED:
              row.add(c.getLong(4) * 1000L);
              break;
            case Document.COLUMN_FLAGS:
              row.add(0);
              break;
            default:
              row.add(null);
          }
        }
      }
    }
    return result;
  }

  @Override
  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri u, String w, String[] a) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri u, ContentValues v, String w, String[] a) {
    throw new UnsupportedOperationException();
  }
}
