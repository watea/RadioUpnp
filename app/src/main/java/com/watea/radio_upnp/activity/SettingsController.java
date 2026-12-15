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

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.model.Radios;
import com.watea.radio_upnp.service.RadioService;

class SettingsController {
  // 7th colour of the palette (cyan)
  private static final int DEFAULT_ACCENT_INDEX = 6;
  @NonNull
  private final MainActivity mainActivity;
  @NonNull
  private final SharedPreferences sharedPreferences;
  // Built on first show, once activity theme is set
  @Nullable
  private Page page;

  SettingsController(@NonNull MainActivity mainActivity) {
    this.mainActivity = mainActivity;
    sharedPreferences = Radios.getAppPreferences(mainActivity);
  }

  int getThemeResId() {
    final Theme theme = getTheme();
    final int uiMode = mainActivity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    return (((theme == Theme.SYSTEM) && (uiMode == Configuration.UI_MODE_NIGHT_NO)) || (theme == Theme.LIGHT)) ?
      R.style.AppTheme_Light : R.style.AppTheme_Dark;
  }

  // Theme overlay for the accent color chosen in settings
  int getAccentOverlayResId() {
    final TypedArray overlays = mainActivity.getResources().obtainTypedArray(R.array.accent_overlays);
    try {
      final int index = sharedPreferences.getInt(mainActivity.getString(R.string.key_accent_color), DEFAULT_ACCENT_INDEX);
      return overlays.getResourceId(((index >= 0) && (index < overlays.length())) ? index : DEFAULT_ACCENT_INDEX, 0);
    } finally {
      overlays.recycle();
    }
  }

  boolean isTileLayout() {
    return getLayout() == Layout.TILE;
  }

  boolean isPlayLastRadio() {
    return sharedPreferences.getBoolean(mainActivity.getString(R.string.key_play_last_radio), true);
  }

  void show() {
    if (page == null) {
      page = build();
    }
    page.show();
  }

  @NonNull
  private Layout getLayout() {
    return Layout.valueOf(sharedPreferences.getString(mainActivity.getString(R.string.key_layout), Layout.TILE.toString()));
  }

  @NonNull
  private Theme getTheme() {
    return Theme.valueOf(sharedPreferences.getString(mainActivity.getString(R.string.key_theme), Theme.DARK.toString()));
  }

  @NonNull
  @SuppressLint("InflateParams")
  private Page build() {
    final View view = LayoutInflater.from(mainActivity).inflate(R.layout.view_settings, null);
    // Theme
    ((RadioButton) view.findViewById(getTheme().radioButtonId)).setChecked(true);
    ((RadioGroup) view.findViewById(R.id.theme_radio_group)).setOnCheckedChangeListener((group, checkedId) -> {
      final Theme theme = Theme.fromRadioButtonId(checkedId);
      if (theme != getTheme()) {
        sharedPreferences.edit().putString(mainActivity.getString(R.string.key_theme), theme.toString()).apply();
        assert page != null;
        page.dismiss();
        mainActivity.recreate();
      }
    });
    // Layout
    ((RadioButton) view.findViewById((getLayout() == Layout.TILE) ? R.id.tile_radio_button : R.id.row_radio_button)).setChecked(true);
    ((RadioGroup) view.findViewById(R.id.layout_radio_group)).setOnCheckedChangeListener((group, checkedId) -> {
      final Layout layout = (checkedId == R.id.row_radio_button) ? Layout.ROW : Layout.TILE;
      if (layout != getLayout()) {
        sharedPreferences.edit().putString(mainActivity.getString(R.string.key_layout), layout.toString()).apply();
        mainActivity.getSupportFragmentManager().getFragments().stream()
          .filter(fragment -> fragment instanceof MainFragment)
          .findFirst()
          .ifPresent(mainFragment -> ((MainFragment) mainFragment).setLayoutManager());
      }
    });
    // Accent color: rows of round swatches
    final LinearLayout accentContainer = view.findViewById(R.id.accent_color_container);
    final int[] colors = mainActivity.getResources().getIntArray(R.array.accent_colors);
    final int selected = sharedPreferences.getInt(mainActivity.getString(R.string.key_accent_color), DEFAULT_ACCENT_INDEX);
    final float density = mainActivity.getResources().getDisplayMetrics().density;
    final int size = Math.round(42 * density);
    final int margin = Math.round(5 * density);
    LinearLayout row = null;
    for (int i = 0; i < colors.length; i++) {
      if ((i % 6) == 0) {
        row = new LinearLayout(mainActivity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        accentContainer.addView(row);
      }
      final GradientDrawable swatch = new GradientDrawable();
      swatch.setShape(GradientDrawable.RECTANGLE);
      swatch.setCornerRadius(5 * density);
      swatch.setColor(colors[i]);
      if (i == selected) {
        swatch.setStroke(Math.round(3 * density), Color.WHITE);
      }
      final View swatchView = new View(mainActivity);
      swatchView.setBackground(swatch);
      final LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(size, size);
      layoutParams.setMargins(margin, margin, margin, margin);
      final int index = i;
      swatchView.setOnClickListener(v -> {
        if (index != sharedPreferences.getInt(mainActivity.getString(R.string.key_accent_color), DEFAULT_ACCENT_INDEX)) {
          sharedPreferences.edit().putInt(mainActivity.getString(R.string.key_accent_color), index).apply();
          assert page != null;
          page.dismiss();
          mainActivity.recreate();
        }
      });
      row.addView(swatchView, layoutParams);
    }
    // PCM
    final boolean isPcm = sharedPreferences.getBoolean(mainActivity.getString(R.string.key_pcm_mode), RadioService.KEY_PCM_MODE_DEFAULT);
    ((RadioButton) view.findViewById(isPcm ? R.id.pcm_radio_button : R.id.passthrough_radio_button)).setChecked(true);
    // One explanation, for the chosen mode
    final TextView streamModeHint = view.findViewById(R.id.stream_mode_hint);
    streamModeHint.setText(isPcm ? R.string.pcm_radio_button_hint : R.string.passthrough_radio_button_hint);
    ((RadioGroup) view.findViewById(R.id.pcm_radio_group)).setOnCheckedChangeListener((group, checkedId) -> {
      final boolean isPcmChecked = (checkedId == R.id.pcm_radio_button);
      streamModeHint.setText(isPcmChecked ? R.string.pcm_radio_button_hint : R.string.passthrough_radio_button_hint);
      sharedPreferences.edit().putBoolean(mainActivity.getString(R.string.key_pcm_mode), isPcmChecked).commit();
    });
    // Play last radio
    final CompoundButton playLastRadioCheckBox = view.findViewById(R.id.play_last_radio_check_box);
    playLastRadioCheckBox.setChecked(isPlayLastRadio());
    playLastRadioCheckBox.setOnCheckedChangeListener((buttonView, isChecked) ->
      sharedPreferences.edit().putBoolean(mainActivity.getString(R.string.key_play_last_radio), isChecked).apply());
    return new Page(mainActivity, R.string.title_settings).setView(view);
  }

  private enum Layout {
    TILE, ROW
  }

  private enum Theme {
    SYSTEM(R.id.system_radio_button), DARK(R.id.dark_radio_button), LIGHT(R.id.light_radio_button);

    final int radioButtonId;

    Theme(int radioButtonId) {
      this.radioButtonId = radioButtonId;
    }

    @NonNull
    static Theme fromRadioButtonId(int radioButtonId) {
      for (final Theme theme : values()) {
        if (theme.radioButtonId == radioButtonId) {
          return theme;
        }
      }
      return SYSTEM;
    }
  }
}