// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Owns a gesture from DOWN to UP. Supports scrub-delete, space cursor, key popup, and long-press popups. */
final class TouchBoard extends ScrollView {
  private final AminIme ime;
  private final EdgeSwipe edge;
  final PanelInput panelInput;
  private boolean swallowing;
  private final ArrayList<View> buttons = new ArrayList<>();
  private final Rect rect = new Rect();
  private View current, initial, hoveredKey;
  private boolean owned, cancelled, scrolling, hoverActive;
  private int pointer;
  private float lastY;
  private boolean onSpace, dragging, exploring;
  private float anchorX, anchorY;
  private final int step;
  private final android.os.Handler timer = new android.os.Handler(android.os.Looper.getMainLooper());
  private boolean onEnter;
  private View heldDelete;
  private boolean repeated, scrubbingDelete;
  private int deletePointer;
  private float deleteAnchorX;
  private android.view.inputmethod.InputConnection deleteField;
  private final Runnable repeatDelete =
      new Runnable() {
        public void run() {
          if (!deleteValid() || scrubbingDelete) {
            if (!scrubbingDelete) stopDelete();
            return;
          }
          repeated = true;
          if (ime.deleteStep() && deleteValid()) timer.postDelayed(this, 45);
        }
      };

  private boolean deleteValid() {
    return heldDelete != null
        && heldDelete == ime.deleteTarget()
        && deleteField != null
        && deleteField == ime.getCurrentInputConnection();
  }

  private void stopDelete() {
    timer.removeCallbacks(repeatDelete);
    if (heldDelete != null) heldDelete.setPressed(false);
    heldDelete = null;
    deleteField = null;
    scrubbingDelete = false;
  }

  boolean cancelDeleteForClick() {
    boolean consumed = heldDelete != null && (repeated || scrubbingDelete);
    if (heldDelete != null) cancelGesture();
    return consumed;
  }

  private boolean handleDelete(MotionEvent event, int action) {
    if (heldDelete == null) return false;
    if (action == MotionEvent.ACTION_CANCEL
        || event.getPointerCount() != 1
        || event.getPointerId(0) != deletePointer
        || !deleteValid()) {
      cancelGesture();
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE && ime.scrubDeleteEnabled()) {
      float dx = deleteAnchorX - event.getX();
      int wordStep = Math.max(Ui.dp(ime, 26), step);
      if (dx >= wordStep) {
        if (!scrubbingDelete) {
          scrubbingDelete = true;
          repeated = true;
          timer.removeCallbacks(repeatDelete);
        }
        int count = (int) (dx / wordStep);
        deleteAnchorX -= count * wordStep;
        for (int i = 0; i < count; i++) ime.deleteWord();
      }
      return true;
    }
    if (!scrubbingDelete && !inside(heldDelete, event)) {
      cancelGesture();
    } else if (action == MotionEvent.ACTION_UP) {
      View key = heldDelete;
      boolean click = !repeated && !scrubbingDelete;
      stopDelete();
      if (click) ime.releaseKey(key);
    }
    return true;
  }

  private final Runnable picker = this::openPicker;
  private final Runnable emoji = this::openEmoji;
  private final Runnable longPressChar = this::openCharPopup;

  private void openCharPopup() {
    if (cancelled || initial == null || !ime.isCharacterKey(initial)) return;
    if (ime.showCharPopup(initial)) {
      View key = initial;
      cancelled = true;
      ime.hideKeyPreview();
      if (current != null) current.setPressed(false);
      current = null;
      initial = null;
      if (key != null) key.setPressed(false);
    }
  }

  private void openEmoji() {
    if (!onEnter || cancelled || initial == null || initial != ime.enterShortcut()) return;
    View key = initial;
    cancelGesture();
    key.performLongClick();
  }

  private void openPicker() {
    if (onSpace && !dragging && !cancelled && !exploring && ime.cursorGestureEnabled()) {
      View key = initial;
      cancelGesture();
      if (key != null) key.performLongClick();
    }
  }

  private boolean startsOnSpace(MotionEvent event) {
    return ime.cursorGestureEnabled() && inside(ime.spaceKey(), event);
  }

  private boolean inside(View key, MotionEvent event) {
    if (key == null
        || !key.isEnabled()
        || key.getVisibility() != VISIBLE
        || event.getY() < 0
        || event.getY() >= getHeight() - getPaddingBottom()) return false;
    key.getDrawingRect(rect);
    offsetDescendantRectToMyCoords(key, rect);
    return rect.contains((int) event.getX() + getScrollX(), (int) event.getY() + getScrollY());
  }

  private void trackSpace(MotionEvent event) {
    if (!ime.cursorGestureEnabled() || (exploring && !ime.canExplore())) {
      cancelGesture();
      return;
    }
    float dx = event.getX() - anchorX;
    float dy = Math.abs(event.getY() - anchorY);
    if (dy > (dragging ? step * 2 : step) && (dragging || dy >= Math.abs(dx))) {
      cancelGesture();
      return;
    }
    int moves = (int) (dx / step);
    if (moves != 0) {
      if (!dragging) {
        timer.removeCallbacks(picker);
        ime.stopExploring();
        dragging = true;
      }
      anchorX += moves * step;
      ime.moveBy(moves, true);
    }
    if (event.getActionMasked() == MotionEvent.ACTION_UP) {
      boolean click = !dragging && startsOnSpace(event);
      View key = initial;
      boolean wasExploring = exploring;
      clear();
      if (click) {
        if (wasExploring) ime.releaseKey(key);
        else key.performClick();
      }
    }
  }

  TouchBoard(AminIme ime) {
    super(ime);
    this.ime = ime;
    edge = new EdgeSwipe(ime);
    panelInput = new PanelInput(this, ime);
    step = Math.max(Ui.dp(ime, 18), ViewConfiguration.get(ime).getScaledTouchSlop() + 1);
  }

  @Override
  protected void onLayout(boolean changed, int l, int t, int r, int b) {
    super.onLayout(changed, l, t, r, b);
    ime.layoutPanel(panelInput);
  }

  private void collect(View view) {
    if (view.getVisibility() != VISIBLE || !view.isEnabled()) return;
    if (view instanceof Button || view instanceof ImageButton) {
      buttons.add(view);
      return;
    }
    if (view instanceof ViewGroup) {
      ViewGroup parent = (ViewGroup) view;
      for (int i = 0; i < parent.getChildCount(); i++) collect(parent.getChildAt(i));
    }
  }

  private View at(float x, float y) {
    if (x < 0 || x >= getWidth() || y < 0 || y >= getHeight() - getPaddingBottom()) return null;
    int px = (int) x + getScrollX(), py = (int) y + getScrollY();
    int best = Integer.MAX_VALUE;
    View hit = null;
    int tolerance = Ui.dp(ime, Palette.gap(ime)) + 1;
    for (View v : buttons) {
      if (!v.isEnabled() || v.getVisibility() != VISIBLE) continue;
      v.getDrawingRect(rect);
      offsetDescendantRectToMyCoords(v, rect);
      int dx = Math.max(0, Math.max(rect.left - px, px - rect.right + 1));
      int dy = Math.max(0, Math.max(rect.top - py, py - rect.bottom + 1));
      if (dx > tolerance || dy > tolerance) continue;
      int dist = dx * dx + dy * dy;
      if (dist < best) {
        best = dist;
        hit = v;
        if (best == 0) break;
      }
    }
    return hit;
  }

  private void point(View v) {
    if (current == v) return;
    timer.removeCallbacks(longPressChar);
    if (current != null) current.setPressed(false);
    current = v;
    if (v != null) {
      v.setPressed(true);
      ime.showKeyPreview(v);
      ime.exploreKey(v);
      if (ime.hasCharPopup(v)) {
        initial = v;
        timer.postDelayed(longPressChar, ime.longPressDelayMs());
      }
    } else {
      ime.hideKeyPreview();
      ime.stopExploring();
    }
  }

  private void clear() {
    timer.removeCallbacks(picker);
    timer.removeCallbacks(emoji);
    timer.removeCallbacks(longPressChar);
    ime.hideKeyPreview();
    onEnter = onSpace = dragging = false;
    if (current != null) current.setPressed(false);
    current = null;
    initial = null;
    buttons.clear();
  }

  private void updateHovered(View next) {
    if (next == hoveredKey) return;
    if (hoveredKey != null) {
      // Do NOT send TYPE_VIEW_HOVER_EXIT (256) while sliding!
      // Sending 256 mid-slide re-enables clickable and causes Jieshuo to click every crossed key.
      hoveredKey.setPressed(false);
    }
    hoveredKey = next;
    if (hoveredKey != null) {
      hoveredKey.setPressed(true);
      ime.showKeyPreview(hoveredKey);
      ime.onHoverKeyEnter(hoveredKey);
    } else {
      ime.hideKeyPreview();
      ime.stopExploring();
    }
  }

  private void clearHover() {
    if (hoveredKey != null) {
      hoveredKey.setPressed(false);
      hoveredKey = null;
    }
    hoverActive = false;
    ime.hideKeyPreview();
  }

  void cancelGesture() {
    stopDelete();
    clearHover();
    panelInput.cancel();
    edge.reset();
    if (owned && !cancelled) ime.stopExploring();
    cancelled = true;
    clear();
  }

  @Override
  public boolean dispatchPopulateAccessibilityEvent(android.view.accessibility.AccessibilityEvent event) {
    // Matches Gboard SoftKeyboardView.dispatchPopulateAccessibilityEvent -> silences child floods.
    return true;
  }

  @Override
  public boolean dispatchHoverEvent(MotionEvent event) {
    // Strict double-tap mode (lift_to_type OFF) or no touch exploration -> normal Android dispatch.
    if (!ime.gboardHoverModeActive()) {
      clearHover();
      return super.dispatchHoverEvent(event);
    }
    if (event.getDeviceId() == 0) return true;
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_HOVER_ENTER) {
      hoverActive = true;
      collect(this);
      updateHovered(at(event.getX(), event.getY()));
      return true;
    }
    if (action == MotionEvent.ACTION_HOVER_MOVE) {
      if (!hoverActive) {
        hoverActive = true;
        collect(this);
      }
      // Sliding across keys or gaps NEVER commits — only updates hovered key and announces it.
      updateHovered(at(event.getX(), event.getY()));
      return true;
    }
    if (action == MotionEvent.ACTION_HOVER_EXIT) {
      float x = event.getX(), y = event.getY();
      boolean insideBoard = x >= 0f && x < getWidth() && y >= 0f && y < getHeight();
      View hit = insideBoard ? at(x, y) : null;
      View target = insideBoard ? (hit != null ? hit : hoveredKey) : null;
      clearHover();
      buttons.clear();
      if (target != null) ime.commitHoverKey(target);
      else ime.stopExploring();
      return true;
    }
    return true;
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    int action = event.getActionMasked();
    boolean up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP;
    if (up) ime.beginRelease(event.getEventTime());
    try {
      return dispatchKeyTouch(event, action);
    } finally {
      if (up) ime.endRelease();
    }
  }

  private boolean dispatchKeyTouch(MotionEvent event, int action) {
    if (action != MotionEvent.ACTION_DOWN && handleDelete(event, action)) return true;
    if (action != MotionEvent.ACTION_DOWN && panelInput.handle(event)) return true;
    if (action == MotionEvent.ACTION_DOWN) {
      boolean reading = ime.stopFieldReading();
      cancelGesture();
      swallowing = false;
      View del = ime.deleteTarget();
      if (event.getPointerCount() == 1 && inside(del, event)) {
        exploring = owned = scrolling = false;
        heldDelete = del;
        deleteField = ime.getCurrentInputConnection();
        deletePointer = event.getPointerId(0);
        deleteAnchorX = event.getX();
        repeated = false;
        scrubbingDelete = false;
        del.setPressed(true);
        ime.exploreKey(del);
        timer.postDelayed(repeatDelete, Math.min(350, ime.longPressDelayMs()));
        return true;
      }
      if (ime.readerOwnsGestures()) {
        exploring = owned = scrolling = false;
        return panelInput.begin(event) || super.dispatchTouchEvent(event);
      }
      exploring = ime.canExplore();
      int bodyY = (int) event.getY() + getScrollY();
      if (event.getPointerCount() == 1 && ime.edgeStart(bodyY))
        edge.begin(event, getWidth(), getHeight() - getPaddingBottom(), reading);
      onSpace = event.getPointerCount() == 1 && startsOnSpace(event);
      onEnter = event.getPointerCount() == 1 && inside(ime.enterShortcut(), event);
      owned = (exploring || onSpace || onEnter) && event.getPointerCount() == 1;
      scrolling = false;
      if (owned) {
        cancelled = false;
        pointer = event.getPointerId(0);
        if (onEnter) {
          initial = ime.enterShortcut();
          if (initial == null) {
            cancelGesture();
            return true;
          }
          if (exploring) point(initial);
          else {
            current = initial;
            current.setPressed(true);
          }
          timer.postDelayed(emoji, ime.longPressDelayMs());
          return true;
        }
        if (onSpace) {
          anchorX = event.getX();
          anchorY = event.getY();
          initial = ime.spaceKey();
          if (exploring) point(initial);
          else {
            current = initial;
            current.setPressed(true);
            timer.postDelayed(picker, ime.longPressDelayMs());
          }
          return true;
        }
        anchorX = event.getX();
        anchorY = event.getY();
        collect(this);
        initial = at(event.getX(), event.getY());
        point(initial);
        return true;
      }
    }
    if (edge.active() && action != MotionEvent.ACTION_DOWN) {
      int direction = edge.update(event);
      if (direction >= 0 && !swallowing) {
        if (!owned) {
          MotionEvent cancel = MotionEvent.obtain(event);
          cancel.setAction(MotionEvent.ACTION_CANCEL);
          super.dispatchTouchEvent(cancel);
          cancel.recycle();
        }
        ime.stopExploring();
        clear();
        owned = false;
        swallowing = true;
      }
      if (direction >= 0 && action == MotionEvent.ACTION_UP) {
        edge.reset();
        swallowing = false;
        ime.edgeAction(direction, edge.wasReading, edge.recording);
        return true;
      }
    }
    if (swallowing) {
      if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) swallowing = false;
      return true;
    }
    if (!owned) {
      boolean handled = super.dispatchTouchEvent(event);
      if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) edge.reset();
      return handled || edge.active();
    }
    if (action == MotionEvent.ACTION_CANCEL) {
      cancelGesture();
      owned = false;
      return true;
    }
    if (action == MotionEvent.ACTION_POINTER_DOWN) {
      cancelGesture();
      scrolling = true;
      lastY = event.getY(0);
      return true;
    }
    if (scrolling && action == MotionEvent.ACTION_MOVE && event.getPointerCount() > 1) {
      scrollBy(0, Math.round(lastY - event.getY(0)));
      lastY = event.getY(0);
      return true;
    }
    if (!cancelled && event.getPointerId(0) != pointer) cancelGesture();
    if (!cancelled && onEnter) {
      if (initial != ime.enterShortcut() || !inside(initial, event)) {
        cancelGesture();
        if (action == MotionEvent.ACTION_UP) owned = false;
      } else if (action == MotionEvent.ACTION_UP) {
        View key = initial;
        boolean wasExploring = exploring;
        owned = false;
        clear();
        if (wasExploring) ime.releaseKey(key);
        else key.performClick();
      }
      return true;
    }
    if (!cancelled && onSpace) {
      if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) trackSpace(event);
      if (action == MotionEvent.ACTION_UP) owned = false;
      return true;
    }
    if (!cancelled && !ime.canExplore()) cancelGesture();
    if (!cancelled && action == MotionEvent.ACTION_UP && ime.flickSymbolsEnabled() && current != null && ime.isCharacterKey(current)) {
      if (event.getY() - anchorY > Math.max(Ui.dp(ime, 26), step)) {
        View flickTarget = current;
        owned = false;
        clear();
        if (ime.insertFlickSymbol(flickTarget)) return true;
        ime.releaseKey(flickTarget);
        return true;
      }
    }
    if (!cancelled && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP))
      point(at(event.getX(), event.getY()));
    if (action == MotionEvent.ACTION_UP) {
      edge.reset();
      View target = current;
      boolean activate =
          !cancelled && target != null && (target == initial || ime.isCharacterKey(target));
      owned = false;
      clear();
      if (activate) ime.releaseKey(target);
      else ime.stopExploring();
    }
    return true;
  }

  @Override
  protected void onDetachedFromWindow() {
    cancelGesture();
    super.onDetachedFromWindow();
  }
}
