package com.amin.keyboard;
import java.util.*;
public final class DownloadPlanTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  check(DownloadPlan.all().length==7);check(Arrays.equals(DownloadPlan.unique(new int[]{0,0,2,1,-1,100,3}),new int[]{0,1,3}));
  check(Arrays.equals(DownloadPlan.decode("0,1,3,3,2,invalid,-1"),new int[]{0,1,3}));
  check(DownloadPlan.encode(new int[]{0,1,0,3}).equals("0,1,3"));
  boolean[] installed=new boolean[8];long[] parts=new long[8];
  check(DownloadPlan.remaining(DownloadPlan.all(),installed,parts)==242457252L);
  parts[0]=1000;check(DownloadPlan.remaining(new int[]{0,0,1},installed,parts)==VoiceCatalog.SIZES[0]+VoiceCatalog.SIZES[1]+VoiceCatalog.SIZES[2]-1000);
  installed[0]=true;installed[2]=true;check(DownloadPlan.remaining(new int[]{0,1},installed,parts)==VoiceCatalog.SIZES[1]);
  parts[1]=Long.MAX_VALUE;check(DownloadPlan.remaining(new int[]{1},installed,parts)==VoiceCatalog.SIZES[1]);
  check(DownloadPlan.remaining(new int[0],installed,parts)==0);
  System.out.println("PASS: unique model packs, persistent queue format, one shared VAD, installed/partial accounting, complete download 242457252 bytes");
 }
}
