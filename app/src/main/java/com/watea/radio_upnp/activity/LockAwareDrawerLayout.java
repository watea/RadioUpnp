/*
 * Copyright (c) 2018-2026. Stephane Treuchot
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to
 * do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */


package com.watea.radio_upnp.activity;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

// While the drawer is locked closed and fully hidden, touches go straight to the
// content: no drawer edge detection or "tap to close" can swallow them
public class LockAwareDrawerLayout extends DrawerLayout {
  public LockAwareDrawerLayout(@NonNull Context context) {
    super(context);
  }

  public LockAwareDrawerLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
  }

  public LockAwareDrawerLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
    super(context, attrs, defStyle);
  }

  private boolean isLockedAndHidden() {
    return (getDrawerLockMode(GravityCompat.START) == LOCK_MODE_LOCKED_CLOSED) &&
      !isDrawerVisible(GravityCompat.START);
  }

  @Override
  public boolean onInterceptTouchEvent(@NonNull MotionEvent ev) {
    return !isLockedAndHidden() && super.onInterceptTouchEvent(ev);
  }

  @Override
  public boolean onTouchEvent(@NonNull MotionEvent ev) {
    return !isLockedAndHidden() && super.onTouchEvent(ev);
  }
}
