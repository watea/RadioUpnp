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

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

// Content shown as a full page (PageFragment), in place of a pop-up dialog
class Page {
  @NonNull
  final List<Action> actions = new ArrayList<>();
  @NonNull
  private final MainActivity mainActivity;
  private final int id;
  private final int title;
  @Nullable
  View view;
  int message = 0;
  // Bottom navigation item to highlight, if any
  int bottomNavigationId = View.NO_ID;
  boolean isShowing = false;
  @Nullable
  private Runnable onShow;

  Page(@NonNull MainActivity mainActivity, int title) {
    this.mainActivity = mainActivity;
    this.title = title;
    id = mainActivity.registerPage(this);
  }

  int getId() {
    return id;
  }

  int getTitle() {
    return title;
  }

  @NonNull
  Page setView(@NonNull View view) {
    this.view = view;
    return this;
  }

  @NonNull
  Page setMessage(int message) {
    this.message = message;
    return this;
  }

  @NonNull
  Page setBottomNavigationId(int bottomNavigationId) {
    this.bottomNavigationId = bottomNavigationId;
    return this;
  }

  // Called each time the page becomes visible
  @NonNull
  Page setOnShow(@Nullable Runnable onShow) {
    this.onShow = onShow;
    return this;
  }

  // Primary action is filled with accent colour; action closes the page first
  @NonNull
  Page addAction(int text, boolean isPrimary, @NonNull Runnable runnable) {
    actions.add(new Action(text, isPrimary, runnable));
    return this;
  }

  void show() {
    isShowing = true;
    mainActivity.showPage(this);
  }

  void dismiss() {
    if (isShowing) {
      isShowing = false;
      mainActivity.closePage(this);
    }
  }

  void onShown() {
    if (onShow != null) {
      onShow.run();
    }
  }

  static class Action {
    final int text;
    final boolean isPrimary;
    @NonNull
    final Runnable runnable;

    Action(int text, boolean isPrimary, @NonNull Runnable runnable) {
      this.text = text;
      this.isPrimary = isPrimary;
      this.runnable = runnable;
    }
  }
}
