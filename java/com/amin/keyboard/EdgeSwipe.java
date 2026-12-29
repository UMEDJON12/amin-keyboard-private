// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.view.MotionEvent;

/** A single direct stroke from the key grid to an outside edge, committed on release. */
final class EdgeSwipe {
  static final String[] keys = {"edge_up","edge_down","edge_right","edge_left"};
  static final String[] actions = {"voice","clipboard","language","read","none"};
  private final AminIme ime;
  private float x,y,previousX,previousY,travel;
  private int width,height,pointer,margin,minimum,deadline;
  private long start;
  private boolean moved,active;
  private int reached;
  boolean wasReading, recording;
  EdgeSwipe(AminIme ime) { this.ime=ime; }

  void begin(MotionEvent e,int w,int h,boolean reading) {
    wasReading=reading;
    recording=AminIme.voiceRunning;
    x=previousX=e.getX();
    y=previousY=e.getY();
    start=e.getEventTime();
    pointer=e.getPointerId(0);
    width=w; height=h;
    String level=ModelStore.saved(ime,"edge_sensitivity","normal");
    boolean low="low".equals(level),high="high".equals(level);
    minimum=Ui.dp(ime,low?98:high?46:68);
    margin=Ui.dp(ime,low?3:high?13:7);
    deadline=low?440:high?900:650;
    moved=false;
    reached=-1;
    travel=0;
    active=true;
  }

  void reset() { active=false; }
  boolean active() { return active; }


  int update(MotionEvent e) {
    int a=e.getActionMasked();
    if (!active) return -1;
    if (e.getPointerCount()!=1 || pointer!=e.getPointerId(0)
        || (a!=MotionEvent.ACTION_MOVE && a!=MotionEvent.ACTION_UP)
        || e.getEventTime()-start>deadline || recording!=AminIme.voiceRunning) {
      reset();
      return -1;
    }
    float px=e.getX(), py=e.getY();
    travel+=(float)Math.hypot(px-previousX,py-previousY);
    previousX=px;previousY=py;
    if(a==MotionEvent.ACTION_MOVE) moved=true;
    float dx=px-x,dy=py-y,ax=Math.abs(dx),ay=Math.abs(dy);
    int direction=-1;
    if (moved && Math.max(ax,ay)>=minimum && travel<=Math.max(ax,ay)*1.32f) {
      if (ax>=1.9f*ay) {
        if (dx<0 && px<=margin) direction=3;
        if (dx>0 && px>=width-margin) direction=2;
      } else if (ay>=1.9f*ax) {
        if (dy<0 && py<=margin) direction=0;
        if (dy>0 && py>=height-margin) direction=1;
      }
    }
    if (reached>=0 && reached!=direction) {
      reset();
      return -1;
    }
    if (direction>=0) reached=direction;
    return direction;
  }
}
