// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class DiagnosticsProvider extends ContentProvider {
  @Override
  public boolean onCreate() {
    return true;
  }

  private File resolve(Uri uri) throws FileNotFoundException {
    if (!(getContext().getPackageName() + ".diagnostics").equals(uri.getAuthority())
        || uri.getPathSegments().size() != 1) throw new FileNotFoundException();
    String name = uri.getLastPathSegment();
    if (name == null || !name.matches("Amin-Keyboard-Diagnostics-[0-9-]+\\.zip"))
      throw new FileNotFoundException();
    try {
      File directory = Diagnostics.reports(getContext()).getCanonicalFile();
      File f = new File(directory, name).getCanonicalFile();
      if (!directory.equals(f.getParentFile()) || !f.isFile()) throw new FileNotFoundException();
      return f;
    } catch (IOException e) {
      throw new FileNotFoundException();
    }
  }

  static Uri uri(Context c, File f) {
    return new Uri.Builder()
        .scheme("content")
        .authority(c.getPackageName() + ".diagnostics")
        .appendPath(f.getName())
        .build();
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
  }

  @Override
  public String getType(Uri uri) {
    return "application/zip";
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
    try {
      File file = resolve(uri);
      String[] columns =
          projection == null
              ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
              : projection;
      MatrixCursor out = new MatrixCursor(columns);
      Object[] row = new Object[columns.length];
      for (int i = 0; i < columns.length; i++)
        row[i] =
            OpenableColumns.DISPLAY_NAME.equals(columns[i])
                ? file.getName()
                : OpenableColumns.SIZE.equals(columns[i]) ? file.length() : null;
      out.addRow(row);
      return out;
    } catch (FileNotFoundException e) {
      return null;
    }
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] args) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri uri, String selection, String[] args) {
    throw new UnsupportedOperationException();
  }
}
