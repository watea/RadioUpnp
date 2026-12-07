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

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.NumberPicker;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionCommand;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.model.Radios;
import com.watea.radio_upnp.service.RadioService;

// Sleep timer UI: duration dialog and set/cancel toggle; the timer runs in RadioService
class SleepController {
  private static final int SLEEP_MIN = 5;
  private static final int SLEEP_MAX = 90;
  @NonNull
  private final MainActivity mainActivity;
  @NonNull
  private final SharedPreferences sharedPreferences;
  @NonNull
  private final AlertDialog alertDialog;
  @NonNull
  private final ActivityResultLauncher<String> notificationPermissionLauncher;

  @SuppressLint("InflateParams")
  SleepController(@NonNull MainActivity mainActivity) {
    this.mainActivity = mainActivity;
    sharedPreferences = Radios.getAppPreferences(mainActivity);
    final AlertDialog.Builder builder = new AlertDialog.Builder(mainActivity);
    final View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.view_sleep, null);
    final NumberPicker minutePicker = view.findViewById(R.id.numberPicker);
    minutePicker.setMinValue(SLEEP_MIN);
    minutePicker.setMaxValue(SLEEP_MAX);
    minutePicker.setValue(getSleep());
    minutePicker.setOnValueChangedListener((picker, oldVal, newVal) ->
      sharedPreferences.edit().putInt(mainActivity.getString(R.string.key_sleep), newVal).apply());
    alertDialog = builder
      .setTitle(R.string.title_sleep)
      .setIcon(R.drawable.ic_hourglass_bottom_white_24dp)
      .setView(view)
      .setPositiveButton(R.string.action_start, (dialogInterface, i) -> mainActivity.getPlayerController().setSleep(true))
      .setNegativeButton(R.string.action_stop, (dialogInterface, i) -> mainActivity.getPlayerController().setSleep(false))
      // Restore checked item
      .setOnDismissListener(dialogInterface -> mainActivity.checkNavigationMenu())
      .create();
    // Duration dialog shown whatever the answer: only the notification needs the permission
    notificationPermissionLauncher = mainActivity.registerForActivityResult(
      new ActivityResultContracts.RequestPermission(),
      isGranted -> alertDialog.show());
  }

  void show() {
    if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
      (mainActivity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
    } else {
      alertDialog.show();
    }
  }

  // Starting restarts a running timer; cancelling ignores a stopped one
  void set(@NonNull MediaController mediaController, boolean isOn, boolean isPlaying) {
    if (isOn) {
      start(mediaController, isPlaying);
    } else if (isSet(mediaController)) {
      cancel(mediaController);
    }
  }

  void toggle(@NonNull MediaController mediaController, boolean isPlaying) {
    if (isSet(mediaController)) {
      cancel(mediaController);
    } else {
      start(mediaController, isPlaying);
    }
  }

  private boolean isSet(@NonNull MediaController mediaController) {
    return mediaController.getSessionExtras().getBoolean(mainActivity.getString(R.string.key_sleep_set), false);
  }

  private void start(@NonNull MediaController mediaController, boolean isPlaying) {
    if (isPlaying) {
      final int sleep = getSleep();
      final Bundle bundle = new Bundle();
      bundle.putInt(mainActivity.getString(R.string.key_sleep), sleep);
      mediaController.sendCustomCommand(new SessionCommand(RadioService.ACTION_SLEEP_SET, Bundle.EMPTY), bundle); // Asynchronous
      mainActivity.tell(mainActivity.getString(R.string.sleep_set, sleep));
    } else {
      mainActivity.tell(R.string.sleep_not_playing);
    }
  }

  private void cancel(@NonNull MediaController mediaController) {
    mediaController.sendCustomCommand(new SessionCommand(RadioService.ACTION_SLEEP_CANCEL, Bundle.EMPTY), Bundle.EMPTY); // Asynchronous
    mainActivity.tell(R.string.sleep_cancelled);
  }

  private int getSleep() {
    return sharedPreferences.getInt(mainActivity.getString(R.string.key_sleep), SLEEP_MIN);
  }
}