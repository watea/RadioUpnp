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

import static android.content.Context.BIND_AUTO_CREATE;

import android.app.AlarmManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.icu.text.DateFormatSymbols;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;

import com.watea.radio_upnp.R;
import java.util.stream.Collectors;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;
import com.watea.radio_upnp.service.AlarmService;

class AlarmController {
  private static final String LOG_TAG = AlarmController.class.getSimpleName();
  @NonNull
  private final MainActivity mainActivity;
  @NonNull
  private final TimePicker timePicker;
  @NonNull
  private final ImageView imageView;
  @NonNull
  private final Spinner radioSpinner;
  // Station change: alarm follows if it is on
  private final AdapterView.OnItemSelectedListener radioSpinnerListener = new AdapterView.OnItemSelectedListener() {
    @Override
    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
      final Radios radios = Radios.getInstance();
      if ((position < 0) || (position >= radios.size()) || (radios.get(position) == radio)) {
        return;
      }
      radio = radios.get(position);
      imageView.setImageBitmap(radio.getIcon());
      if (onOffButton.isChecked()) {
        setAlarm();
      }
    }

    @Override
    public void onNothingSelected(AdapterView<?> parent) {
    }
  };
  @NonNull
  private final TextView textView;
  @NonNull
  private final SwitchCompat onOffButton;
  // Index is Calendar.DAY_OF_WEEK - 1
  @NonNull
  private final ToggleButton[] dayButtons = new ToggleButton[7];
  @NonNull
  private final Page page;
  @NonNull
  private final UserHint batteryOptimisationUserHint;
  @NonNull
  private final TimePicker.OnTimeChangedListener timePickerOnTimeChangedListener;
  private final ServiceConnection alarmConnection = new ServiceConnection() {
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
      alarmService = (AlarmService.AlarmServiceBinder) service;
      alarmService.setListener(() -> {
        if (page.isShowing) {
          onOffButton.setChecked(false);
        }
      });
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
      if (alarmService != null) {
        alarmService.setListener(null);
      }
      alarmService = null;
    }
  };
  @Nullable
  private Radio radio;
  @Nullable
  private AlarmService.AlarmServiceBinder alarmService;

  AlarmController(@NonNull MainActivity mainActivity) {
    this.mainActivity = mainActivity;
    // Build alert dialogs
    batteryOptimisationUserHint = new UserHint(mainActivity, R.string.key_battery_optimization_press_got_it, R.string.battery_optimization);
    final View view = LayoutInflater.from(mainActivity).inflate(R.layout.view_alarm, null);
    timePicker = view.findViewById(R.id.timePicker);
    timePicker.setIs24HourView(true);
    onOffButton = view.findViewById(R.id.on_off_button);
    onOffButton.setOnClickListener(v -> {
      if (!onOffButton.isChecked()) {
        cancelAlarm();
      } else if (setAlarm()) {
        batteryOptimisationUserHint.show();
      }
    });
    // Running alarm follows time changes
    timePickerOnTimeChangedListener = (v, h, m) -> {
      if (onOffButton.isChecked()) {
        setAlarm();
      }
    };
    imageView = view.findViewById(R.id.imageView);
    radioSpinner = view.findViewById(R.id.alarm_radio_spinner);
    textView = view.findViewById(R.id.text_view);
    // Day buttons are labelled in locale order
    final ViewGroup daysLayout = view.findViewById(R.id.days);
    final DateFormatSymbols dateFormatSymbols = DateFormatSymbols.getInstance();
    final String[] narrowDays = dateFormatSymbols.getWeekdays(DateFormatSymbols.STANDALONE, DateFormatSymbols.NARROW);
    final String[] fullDays = dateFormatSymbols.getWeekdays();
    // Last child is onOffButton
    for (int i = 0; i < dayButtons.length; i++) {
      final int day = AlarmService.getDayOfWeek(i);
      final ToggleButton dayButton = (ToggleButton) daysLayout.getChildAt(i);
      dayButton.setTextOn(narrowDays[day]);
      dayButton.setTextOff(narrowDays[day]);
      dayButton.setContentDescription(fullDays[day]);
      dayButton.setOnClickListener(v -> onDaysChanged());
      dayButtons[day - 1] = dayButton;
    }
    page = new Page(mainActivity, R.string.title_alarm).setView(view);
  }

  void launch() {
    if (alarmService == null) {
      mainActivity.tell(R.string.alarm_not_available);
      return;
    }
    final AlarmManager alarmManager = (AlarmManager) mainActivity.getSystemService(Context.ALARM_SERVICE);
    if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) && (!alarmManager.canScheduleExactAlarms())) {
      mainActivity.showPermissionDialog(
        R.string.alarm_not_allowed,
        () -> mainActivity.startActivity(
          new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + mainActivity.getPackageName()))),
        // Back from Android settings: open the alarm page if now allowed
        () -> {
          if (alarmManager.canScheduleExactAlarms()) {
            launch();
          }
        });
      return;
    }
    // Alarm radio: the one set, else last played, else first of the list
    final Radios radios = Radios.getInstance();
    radio = alarmService.isStarted() ? alarmService.getRadio() : radios.getLastPlayedRadio(mainActivity);
    if ((radio == null) && !radios.isEmpty()) {
      radio = radios.get(0);
    }
    final boolean isPossible = (radio != null);
    radioSpinner.setOnItemSelectedListener(null);
    final ArrayAdapter<String> radioAdapter = new ArrayAdapter<>(
      mainActivity, R.layout.view_spinner_item, radios.stream().map(Radio::getName).collect(Collectors.toList()));
    radioSpinner.setAdapter(radioAdapter);
    if (isPossible) {
      radioSpinner.setSelection(Math.max(0, radios.indexOf(radio)), false);
    }
    radioSpinner.setEnabled(isPossible);
    radioSpinner.setOnItemSelectedListener(radioSpinnerListener);
    imageView.setImageBitmap(isPossible ? radio.getIcon() : MainActivity.getDefaultIcon(mainActivity));
    textView.setVisibility(isPossible ? View.GONE : View.VISIBLE);
    textView.setText(R.string.no_radio_for_alarm);
    final int days = alarmService.getDays();
    for (int i = 0; i < dayButtons.length; i++) {
      dayButtons[i].setChecked((days & (1 << i)) != 0);
      dayButtons[i].setEnabled(isPossible);
    }
    onOffButton.setChecked(alarmService.isStarted());
    // No day checked disables alarm
    onOffButton.setEnabled(isPossible && (getDays() != 0));
    timePicker.setOnTimeChangedListener(null);
    // Drop any uncommitted keyboard entry left from previous display
    timePicker.clearFocus();
    timePicker.setEnabled(isPossible);
    final int hour = alarmService.getHour();
    final int minute = alarmService.getMinute();
    if ((hour >= 0) && (minute >= 0)) {
      timePicker.setHour(hour);
      timePicker.setMinute(minute);
    }
    if (isPossible) {
      timePicker.setOnTimeChangedListener(timePickerOnTimeChangedListener);
    }
    page.show();
  }

  void onActivityStart() {
    if (!mainActivity.bindService(new Intent(mainActivity, AlarmService.class), alarmConnection, BIND_AUTO_CREATE)) {
      Log.e(LOG_TAG, "Internal failure; AlarmService not bound");
    }
  }

  void onActivityStop() {
    mainActivity.unbindService(alarmConnection);
    // Force suspended connection
    alarmConnection.onServiceDisconnected(null);
  }

  // No day checked cancels alarm; running alarm follows days changes
  private void onDaysChanged() {
    final boolean hasDays = (getDays() != 0);
    onOffButton.setEnabled(hasDays);
    if (!onOffButton.isChecked()) {
      return;
    }
    if (hasDays) {
      setAlarm();
    } else {
      cancelAlarm();
    }
  }

  private void cancelAlarm() {
    onOffButton.setChecked(false);
    if (alarmService == null) {
      abort(R.string.alarm_not_available);
    } else {
      alarmService.cancelAlarm();
    }
  }

  // On failure, alarm is cancelled
  private boolean setAlarm() {
    assert radio != null;
    if (alarmService == null) {
      onOffButton.setChecked(false);
      abort(R.string.alarm_not_available);
      return false;
    }
    // Commit keyboard entry; listener detached so that alarm is not set twice
    timePicker.setOnTimeChangedListener(null);
    timePicker.clearFocus();
    timePicker.setOnTimeChangedListener(timePickerOnTimeChangedListener);
    if (alarmService.setAlarm(timePicker.getHour(), timePicker.getMinute(), getDays(), radio.getId())) {
      return true;
    }
    onOffButton.setChecked(false);
    alarmService.cancelAlarm();
    abort(R.string.alarm_can_not_be_set);
    return false;
  }

  // Closes the dialog, which would hide the message
  private void abort(int message) {
    page.dismiss();
    mainActivity.tell(message);
  }

  // Bit index is Calendar.DAY_OF_WEEK - 1
  private int getDays() {
    int days = 0;
    for (int i = 0; i < dayButtons.length; i++) {
      if (dayButtons[i].isChecked()) {
        days |= 1 << i;
      }
    }
    return days;
  }
}