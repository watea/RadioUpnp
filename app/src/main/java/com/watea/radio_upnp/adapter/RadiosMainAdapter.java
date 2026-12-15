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

package com.watea.radio_upnp.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class RadiosMainAdapter extends RadiosDisplayAdapter<RadiosMainAdapter.ViewHolder> {
  @NonNull
  private final CurrentRadioListenerSetter currentRadioListenerSetter;
  @NonNull
  private final BooleanSupplier isTileLayout;
  @Nullable
  private Radio currentRadio;

  public RadiosMainAdapter(
    @NonNull Supplier<List<Radio>> radiosSupplier,
    @NonNull RecyclerView recyclerView,
    @NonNull Listener listener,
    @NonNull CurrentRadioListenerSetter currentRadioListenerSetter,
    @NonNull BooleanSupplier isTileLayout) {
    super(() -> new ArrayList<>(radiosSupplier.get()), R.layout.row_radio, recyclerView, listener);
    this.isTileLayout = isTileLayout;
    this.currentRadioListenerSetter = currentRadioListenerSetter;
    this.currentRadioListenerSetter.setListener(this::onCurrentRadioChange);
  }

  @Override
  @NonNull
  public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new ViewHolder(getView(parent));
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    currentRadioListenerSetter.setListener(null);
  }

  @Override
  void onRadiosUpdate(@NonNull Runnable indexedUpdate) {
    onRadiosUpdate();
  }

  @Override
  void onRadiosUpdate() {
    if (!Radios.isInit()) {
      return;
    }
    final List<Radio> oldRadios = getRadios();
    setRadios();
    final List<Radio> newRadios = getRadios();
    DiffUtil.calculateDiff(new DiffUtil.Callback() {
      @Override
      public int getOldListSize() {
        return oldRadios.size();
      }

      @Override
      public int getNewListSize() {
        return newRadios.size();
      }

      @Override
      public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
        return oldRadios.get(oldItemPosition) == newRadios.get(newItemPosition);
      }

      @Override
      public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
        return true;
      }
    }).dispatchUpdatesTo(this);
    onCountChange();
  }

  @Override
  void onRadioChange(@NonNull Radio radio) {
    onRadiosUpdate();
    super.onRadioChange(radio);
  }

  private void onCurrentRadioChange(@Nullable Radio radio) {
    notifyItemChanged();
    currentRadio = radio;
    notifyItemChanged();
  }

  private void notifyItemChanged() {
    if (currentRadio != null) {
      notifyItemChanged(indexOf(currentRadio));
    }
  }

  public interface CurrentRadioListenerSetter {
    void setListener(@Nullable Consumer<Radio> listener);
  }

  public interface Listener extends RadiosDisplayAdapter.Listener {
    boolean onLongClick(@Nullable Uri webPageUri);
  }

  public class ViewHolder extends RadiosDisplayAdapter<?>.ViewHolder {
    private final int backgroundColor;
    private final int windowBackgroundColor;
    private final int textColor;
    @NonNull
    private final Context context;

    ViewHolder(@NonNull View itemView) {
      super(itemView, R.id.row_radio_name_text_view);
      backgroundColor = getTextViewColor(R.attr.barButtonColor);
      textColor = getTextViewColor(android.R.attr.textColorPrimary);
      windowBackgroundColor = getTextViewColor(android.R.attr.windowBackground);
      radioTextView.setOnLongClickListener(v -> ((Listener) listener).onLongClick(radio.getWebPageUri()));
      context = itemView.getContext();
    }

    @Override
    void setView(@NonNull Radio radio) {
      super.setView(radio);
      // Change background color for current radio
      final int radioBackgroundColor = (radio == currentRadio) ? backgroundColor : getDominantColor(this.radio.getIcon());
      // Rounded like the buttons
      final GradientDrawable background = new GradientDrawable();
      background.setColor(radioBackgroundColor);
      background.setCornerRadius(5 * context.getResources().getDisplayMetrics().density);
      radioTextView.setBackground(background);
      radioTextView.setTextColor(
        (UiUtils.hasSufficientContrast(textColor, radioBackgroundColor) ||
          UiUtils.isMoreThanHalfTransparent(radioBackgroundColor)) ?
          textColor : windowBackgroundColor);
      final int tileSize = context.getResources().getDimensionPixelSize(R.dimen.tile_size);
      final boolean isTile = isTileLayout.getAsBoolean();
      radioTextView.getLayoutParams().width = isTile ? tileSize : ViewGroup.LayoutParams.MATCH_PARENT;
      radioTextView.getLayoutParams().height = isTile ? tileSize : context.getResources().getDimensionPixelSize(R.dimen.row_height);
    }

    @Override
    void setImage(@NonNull BitmapDrawable bitmapDrawable) {
      final boolean isTile = isTileLayout.getAsBoolean();
      radioTextView
        .setCompoundDrawablesRelativeWithIntrinsicBounds(
          isTile ? null : bitmapDrawable,
          isTile ? bitmapDrawable : null,
          null,
          null);
    }

    private int getDominantColor(@NonNull Bitmap bitmap) {
      return Radio.createScaledBitmap(bitmap, 1).getPixel(0, 0);
    }

    private int getTextViewColor(int color) {
      return UiUtils.getThemeAttributeColor(radioTextView.getContext(), color);
    }
  }
}