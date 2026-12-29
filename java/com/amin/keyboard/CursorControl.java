// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.icu.text.BreakIterator;
import android.view.inputmethod.*;
import java.util.Locale;

/** One gesture update. Never retains the field text or copies it into the clipboard. */
final class CursorControl {
  static final class Result {
    final String crossed;
    final boolean moved;
    Result(boolean moved, String crossed) {
      this.moved = moved;
      this.crossed = crossed;
    }
  }

  // Null tells the caller to let the editor handle ordinary left/right keys.
  static Result move(InputConnection connection, int steps) {
    ExtractedTextRequest request = new ExtractedTextRequest();
    request.hintMaxChars = 512;
    ExtractedText field = connection.getExtractedText(request, 0);
    if (field == null || field.text == null || field.startOffset < 0
        || field.partialStartOffset >= 0 || field.selectionStart < 0 || field.selectionEnd < 0
        || field.selectionStart > field.text.length() || field.selectionEnd > field.text.length())
      return null;

    boolean forward = steps > 0;
    int count = Math.abs(steps);
    boolean selected = field.selectionStart != field.selectionEnd;
    int origin = forward ? Math.max(field.selectionStart, field.selectionEnd)
                         : Math.min(field.selectionStart, field.selectionEnd);
    if (selected) count--; // Moving first collapses the selection. Never read a selection aloud.
    int start = Math.max(0,origin - 256);
    int end = Math.min(field.text.length(),origin + 256);
    String sample = field.text.subSequence(start,end).toString();
    // In a bidirectional run the editor knows the visual order of caret stops.
    if (java.text.Bidi.requiresBidi(sample.toCharArray(),0,sample.length())) return null;
    BreakIterator breaks = BreakIterator.getCharacterInstance(Locale.ROOT);
    breaks.setText(sample);
    int position = origin - start;
    String crossed = null;
    for (int i=0; i<count; i++) {
      int next = forward ? breaks.following(position) : breaks.preceding(position);
      if (next == BreakIterator.DONE) {
        if (i==0 && !selected && (forward || field.startOffset != 0)) return null;
        break;
      }
      if ((next == 0 && start > 0) || (next == sample.length() && end < field.text.length()))
        return null;
      int left = Math.min(position,next), right = Math.max(position,next);
      crossed = right-left <= 32 ? sample.substring(left,right) : null;
      position = next;
    }
    int offset = start + position;
    if (!selected && offset == origin) return new Result(false,null);
    int absolute = field.startOffset + offset;
    if (absolute < 0 || !connection.setSelection(absolute,absolute)) return null;
    return new Result(true,crossed);
  }
}
