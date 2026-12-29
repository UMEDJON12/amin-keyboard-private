// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

public final class AminApplication extends android.app.Application {
  @Override
  public void onCreate() {
    super.onCreate();
    Diagnostics.install(this);
    ModelStore.restore(this);
  }
}
