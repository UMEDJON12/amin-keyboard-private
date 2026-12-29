// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.graphics.Rect;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;

/** Handles actual touches, never accessibility exploration or synthetic hover exits. */
final class PanelInput {
  private final TouchBoard board;
  private final AminIme ime;
  private final ArrayList<Hit> hits = new ArrayList<>();
  private final SparseArray<View> held = new SparseArray<>();
  private int tolerance;
  private boolean tracking;

  private static final class Hit {
    final View key;
    final Rect box = new Rect();
    Hit(View key) { this.key = key; }
  }

  PanelInput(TouchBoard board, AminIme ime) { this.board=board; this.ime=ime; }

  void layout(Iterable<View> entries, int gap) {
    hits.clear();
    tolerance=gap;
    for (View key: entries) {
      // Space uses Android long-press for the input method picker.
      if (key == ime.spaceKey() || key.getWidth()==0 || !ime.currentEntry(key)) continue;
      Hit hit=new Hit(key);
      key.getDrawingRect(hit.box);
      board.offsetDescendantRectToMyCoords(key, hit.box);
      hits.add(hit);
    }
  }

  private View find(float x, float y) {
    if (x<0 || y<0 || x>=board.getWidth() || y>=board.getHeight()-board.getPaddingBottom()) return null;
    int px=(int)x+board.getScrollX(), py=(int)y+board.getScrollY();
    int best=Integer.MAX_VALUE;
    View result=null;
    for (Hit hit:hits) {
      Rect b=hit.box;
      if (py<b.top-tolerance || py>=b.bottom+tolerance) continue;
      if (px<b.left-tolerance || px>=b.right+tolerance) continue;
      if (!ime.currentEntry(hit.key)) continue;
      int dx=Math.max(0,Math.max(b.left-px,px-b.right+1));
      int dy=Math.max(0,Math.max(b.top-py,py-b.bottom+1));
      int distance=dx*dx+dy*dy;
      if (distance<best) { best=distance; result=hit.key; }
      if (distance==0) break;
    }
    return result;
  }

  boolean begin(MotionEvent e) {
    if (e.getPointerCount()!=1 || board.canScrollVertically(-1) || board.canScrollVertically(1)) return false;
    View hit=find(e.getX(),e.getY());
    if (hit==null) return false;
    tracking=true;
    press(e.getPointerId(0),hit);
    return true;
  }

  private void press(int id, View hit) {
    held.put(id,hit);
    hit.setPressed(true);
  }

  private void release(int id) {
    View hit=held.get(id);
    held.remove(id);
    if (hit!=null && held.indexOfValue(hit)<0) hit.setPressed(false);
  }

  void accessibilityClick(View key) {
    for(int i=held.size()-1;i>=0;i--)
      if(held.valueAt(i)==key) release(held.keyAt(i));
  }

  void cancel() {
    tracking=false;
    for(int i=0;i<held.size();i++) held.valueAt(i).setPressed(false);
    held.clear();
  }

  boolean handle(MotionEvent e) {
    if (!tracking) return false;
    int action=e.getActionMasked(), index=e.getActionIndex();
    if (action==MotionEvent.ACTION_CANCEL || AminIme.voiceRunning) {
      cancel();
      return true;
    }
    if (action==MotionEvent.ACTION_POINTER_DOWN) {
      View hit=find(e.getX(index),e.getY(index));
      if (hit!=null) press(e.getPointerId(index),hit);
    } else if (action==MotionEvent.ACTION_MOVE) {
      for (int i=0;i<e.getPointerCount();i++) {
        int id=e.getPointerId(i);
        View hit=held.get(id);
        if (hit!=null && find(e.getX(i),e.getY(i))!=hit) release(id);
      }
    } else if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP) {
      int id=e.getPointerId(index);
      View hit=held.get(id);
      release(id);
      if (action==MotionEvent.ACTION_UP) cancel();
      if (hit!=null && hit==find(e.getX(index),e.getY(index))) hit.performClick();
    }
    return true;
  }
}
